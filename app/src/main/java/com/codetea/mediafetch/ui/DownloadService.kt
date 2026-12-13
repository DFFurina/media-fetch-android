package com.codetea.mediafetch.ui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.codetea.mediafetch.App
import com.codetea.mediafetch.core.DownloadTask
import com.codetea.mediafetch.core.Downloader

/** 前台服务：把下载进度同步到通知栏 */
class DownloadService : LifecycleService() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat(buildNotification("准备中", "等待任务"))
        Downloader.onChanged = { refresh() }
        refresh()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        refresh()
        return START_STICKY
    }

    override fun onDestroy() {
        Downloader.onChanged = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** 统计任务状态并更新同一个 id=1 的通知 */
    private fun refresh() {
        val list = Downloader.tasks.value.orEmpty()
        if (list.isEmpty()) {
            // LiveData 是 postValue 推的，刚入队时可能还没到，稍后再看一次
            if (Downloader.activeCount() > 0) {
                handler.removeCallbacksAndMessages(null)
                handler.postDelayed({ refresh() }, 300)
                return
            }
            stopSelf()
            return
        }
        val running = list.filter { it.state == DownloadTask.State.RUNNING }
        val active = list.count {
            it.state == DownloadTask.State.RUNNING || it.state == DownloadTask.State.QUEUED
        }
        val done = list.count { it.state == DownloadTask.State.DONE }
        val failed = list.count { it.state == DownloadTask.State.FAILED }

        val title = if (active > 0) "下载中 $active 项" else "全部完成"
        val text = when {
            running.isNotEmpty() -> "${running[0].title} ${running[0].progress}%"
            active > 0 -> "排队等待中"
            failed > 0 -> "完成 $done 项，失败 $failed 项"
            else -> "完成 $done 项"
        }
        val n = buildNotification(title, text, active > 0)
        try {
            NotificationManagerCompat.from(this).notify(NOTIFY_ID, n)
        } catch (_: Throwable) {
        }
    }

    private fun buildNotification(title: String, text: String, ongoing: Boolean = true): android.app.Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, App.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
    }

    private fun startForegroundCompat(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFY_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFY_ID, notification)
        }
    }

    companion object {
        private const val NOTIFY_ID = 1

        fun start(ctx: Context) {
            val intent = Intent(ctx, DownloadService::class.java)
            try {
                ContextCompat.startForegroundService(ctx, intent)
            } catch (_: Throwable) {
            }
        }
    }
}
