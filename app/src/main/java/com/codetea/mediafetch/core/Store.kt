package com.codetea.mediafetch.core

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** 落盘目标。SAF 或应用私有目录两种后端。 */
interface Sink {
    val label: String
    fun exists(rel: String): Boolean
    fun openOut(rel: String): OutputStream
    fun delete(rel: String)
    /** 对用户可见的完整路径展示 */
    fun display(rel: String): String
}

class FileSink(private val root: File) : Sink {
    override val label: String get() = root.absolutePath

    override fun exists(rel: String): Boolean = File(root, rel).isFile

    override fun openOut(rel: String): OutputStream {
        val f = File(root, rel)
        f.parentFile?.mkdirs()
        return f.outputStream()
    }

    override fun delete(rel: String) {
        File(root, rel).delete()
    }

    override fun display(rel: String): String = File(root, rel).absolutePath
}

class SafSink(private val ctx: Context, tree: Uri) : Sink {
    private val root: DocumentFile =
        DocumentFile.fromTreeUri(ctx, tree) ?: throw IOException("无法打开所选目录")

    override val label: String get() = root.name ?: root.uri.toString()

    private fun dir(relDir: String, create: Boolean): DocumentFile? {
        var d: DocumentFile = root
        for (seg in relDir.split('/')) {
            if (seg.isBlank()) continue
            val next = d.findFile(seg)
            d = when {
                next != null && next.isDirectory -> next
                next != null -> return null
                create -> d.createDirectory(seg) ?: return null
                else -> return null
            }
        }
        return d
    }

    private fun split(rel: String): Pair<String, String> {
        val idx = rel.lastIndexOf('/')
        return if (idx < 0) "" to rel else rel.substring(0, idx) to rel.substring(idx + 1)
    }

    override fun exists(rel: String): Boolean {
        val (d, n) = split(rel)
        return dir(d, false)?.findFile(n)?.isFile == true
    }

    override fun openOut(rel: String): OutputStream {
        val (d, n) = split(rel)
        val folder = dir(d, true) ?: throw IOException("无法创建目录: $d")
        folder.findFile(n)?.delete()
        val f = folder.createFile(mimeOf(n), n) ?: throw IOException("无法创建文件: $n")
        return ctx.contentResolver.openOutputStream(f.uri, "wt")
            ?: throw IOException("无法写入: $n")
    }

    override fun delete(rel: String) {
        val (d, n) = split(rel)
        dir(d, false)?.findFile(n)?.delete()
    }

    override fun display(rel: String): String = "${root.name ?: "SAF"}/$rel"

    private fun mimeOf(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "mp3" -> "audio/mpeg"
        "flac" -> "audio/flac"
        "m4a" -> "audio/mp4"
        "mp4" -> "video/mp4"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "json" -> "application/json"
        else -> "text/plain"
    }
}

/** 输出目录管理：优先 SAF，未选则用应用外部私有目录 */
object Store {
    private lateinit var appCtx: Context

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
    }

    private val fallbackRoot: File
        get() = File(appCtx.getExternalFilesDir(null) ?: appCtx.filesDir, "MediaFetch")

    fun setTree(uri: Uri?) {
        Prefs.treeUri = uri?.toString()
        Prefs.localDirLabel = null
    }

    fun currentLabel(): String = Prefs.treeUri?.let { uri ->
        try {
            SafSink(appCtx, Uri.parse(uri)).label
        } catch (_: Throwable) {
            null
        }
    } ?: fallbackRoot.absolutePath

    fun sink(): Sink {
        val raw = Prefs.treeUri
        if (raw != null) {
            try {
                return SafSink(appCtx, Uri.parse(raw))
            } catch (e: Throwable) {
                Logs.w("输出目录失效，回退到应用目录: ${e.message}")
            }
        }
        return FileSink(fallbackRoot)
    }

    /**
     * 把临时文件发布到目标目录。
     * @param subDir 子目录（可为 ""）
     * @param name 文件名（含扩展名）
     * @return 展示路径
     */
    fun publish(subDir: String, name: String, tmp: File): String {
        val rel = if (subDir.isBlank()) name else "$subDir/$name"
        val sink = sink()
        sink.openOut(rel).use { out ->
            tmp.inputStream().use { it.copyTo(out, 1 shl 16) }
        }
        tmp.delete()
        return sink.display(rel)
    }

    /** 纯文本产物（歌词）直接发布 */
    fun publishText(subDir: String, name: String, text: String): String {
        val rel = if (subDir.isBlank()) name else "$subDir/$name"
        val sink = sink()
        sink.openOut(rel).use { out -> out.write(text.toByteArray(Charsets.UTF_8)) }
        return sink.display(rel)
    }

    fun exists(subDir: String, name: String): Boolean {
        val rel = if (subDir.isBlank()) name else "$subDir/$name"
        return try {
            sink().exists(rel)
        } catch (_: Throwable) {
            false
        }
    }
}
