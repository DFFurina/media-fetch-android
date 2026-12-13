package com.codetea.mediafetch.core

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

data class DownloadTask(
    val id: Long,
    val source: String,
    val item: MediaItem,
    val quality: String,
    @Volatile var state: State = State.QUEUED,
    @Volatile var progress: Int = 0,
    @Volatile var detail: String = "",
    @Volatile var savedTo: String = "",
) {
    enum class State { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

    val title: String get() = item.title
}

/**
 * 下载调度器：解析产物 -> 断点续传下载到 cache -> 发布到目标目录。
 * UI 只观察 [tasks]。
 */
object Downloader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val seq = AtomicLong(1)
    private val list = CopyOnWriteArrayList<DownloadTask>()
    private val _tasks = MutableLiveData<List<DownloadTask>>(emptyList())
    val tasks: LiveData<List<DownloadTask>> = _tasks

    private val sem by lazy { Semaphore(Prefs.concurrency.coerceIn(1, 8)) }

    /** DownloadService 用它在任务变化时刷新通知 */
    @Volatile
    var onChanged: (() -> Unit)? = null

    private fun push() {
        _tasks.postValue(list.toList())
        onChanged?.invoke()
    }

    fun activeCount(): Int = list.count { it.state == DownloadTask.State.QUEUED || it.state == DownloadTask.State.RUNNING }

    fun enqueue(engine: SourceEngine, item: MediaItem, quality: String = Prefs.quality(item.source)): DownloadTask {
        val t = DownloadTask(
            id = seq.getAndIncrement(),
            source = item.source,
            item = item,
            quality = quality,
        )
        list.add(0, t)
        push()
        Logs.i("入队 ${item.source} ${item.title} [$quality]")
        scope.launch {
            sem.withPermit { run(t, engine) }
        }
        return t
    }

    fun cancel(id: Long) {
        list.firstOrNull { it.id == id }?.let {
            if (it.state == DownloadTask.State.QUEUED || it.state == DownloadTask.State.RUNNING) {
                it.state = DownloadTask.State.CANCELLED
                it.detail = "已取消"
                push()
            }
        }
    }

    fun retry(task: DownloadTask) {
        val engine = try {
            Registry.engine(task.source)
        } catch (_: Throwable) {
            return
        }
        task.state = DownloadTask.State.QUEUED
        task.progress = 0
        task.detail = ""
        push()
        scope.launch { sem.withPermit { run(task, engine) } }
    }

    fun clearFinished() {
        list.removeAll { it.state == DownloadTask.State.DONE || it.state == DownloadTask.State.FAILED || it.state == DownloadTask.State.CANCELLED }
        push()
    }

    fun remove(id: Long) {
        list.removeAll { it.id == id }
        push()
    }

    private fun tmpFile(taskId: Long, index: Int): File =
        File(com.codetea.mediafetch.App.tmpDir, "${taskId}_$index.part")

    private suspend fun run(task: DownloadTask, engine: SourceEngine) {
        if (task.state == DownloadTask.State.CANCELLED) return
        task.state = DownloadTask.State.RUNNING
        task.progress = 0
        task.detail = "解析地址…"
        push()
        val cancelled = { task.state == DownloadTask.State.CANCELLED }
        try {
            val artifacts = engine.resolve(task.item, task.quality)
            if (artifacts.isEmpty()) throw IllegalStateException("没有可下载的内容")
            val subDir = if (Prefs.perSourceDir) engine.subDir else ""
            val n = artifacts.size
            val saved = ArrayList<String>(n)

            artifacts.forEachIndexed { index, art ->
                if (cancelled()) throw DownloadCancelled()
                task.detail = "(${index + 1}/$n) ${art.fileName}"
                push()

                if (art.inline != null) {
                    Store.publishText(subDir, art.fileName, art.inline)
                    saved.add("${subDir}/${art.fileName}")
                    task.progress = ((index + 1) * 100) / n
                    push()
                    return@forEachIndexed
                }

                val tmp = tmpFile(task.id, index)
                val base = index.toDouble()
                Http.download(task.source, art.url, art.headers, tmp,
                    onProgress = { done, total ->
                        val frac = if (total > 0) (done.toDouble() / total).coerceIn(0.0, 1.0) else 0.0
                        task.progress = (((base + frac) / n) * 100).toInt().coerceIn(0, 100)
                        push()
                    },
                    cancelled = cancelled,
                )
                if (cancelled()) throw DownloadCancelled()
                Store.publish(subDir, art.fileName, tmp)
                saved.add("${subDir}/${art.fileName}")
                task.progress = ((index + 1) * 100) / n
                push()
            }
            task.savedTo = saved.joinToString("\n")
            task.state = DownloadTask.State.DONE
            task.progress = 100
            task.detail = "完成"
            Logs.i("完成 ${task.item.title} -> ${Store.currentLabel()}/$subDir")
        } catch (e: DownloadCancelled) {
            task.state = DownloadTask.State.CANCELLED
            task.detail = "已取消"
            Logs.w("取消 ${task.item.title}")
        } catch (e: Throwable) {
            task.state = DownloadTask.State.FAILED
            task.detail = e.message ?: e.javaClass.simpleName
            Logs.e("失败 ${task.item.title}: ${e.message}")
        } finally {
            push()
        }
    }
}

/** 音源注册表：UI 与下载器统一从这里取引擎，不直接依赖具体实现包 */
object Registry {
    val engines: List<SourceEngine> by lazy {
        listOf(
            com.codetea.mediafetch.netease.NeEngine,
            com.codetea.mediafetch.bilibili.BiliEngine,
        )
    }

    fun engine(source: String): SourceEngine = engines.first { it.source == source }

    fun qr(source: String): QrLoginFlow? = when (source) {
        Sources.NETEASE -> com.codetea.mediafetch.netease.NeLogin
        Sources.BILIBILI -> com.codetea.mediafetch.bilibili.BiliLogin
        else -> null
    }

    fun phone(source: String): PhoneLoginFlow? = when (source) {
        Sources.NETEASE -> com.codetea.mediafetch.netease.NeLogin
        else -> null
    }
}
