package com.codetea.mediafetch

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.codetea.mediafetch.core.Cookies
import com.codetea.mediafetch.core.Prefs
import com.codetea.mediafetch.core.Store

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        Prefs.init(this)
        Cookies.init(this)
        Store.init(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "下载任务", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    companion object {
        const val CHANNEL_ID = "download"

        lateinit var instance: App
            private set

        /** 下载临时目录（cache/DOWNLOAD_TMP），与 Application.getCacheDir() 区分开 */
        val tmpDir: java.io.File
            get() = java.io.File(instance.cacheDir, "tmp").apply { mkdirs() }
    }
}
