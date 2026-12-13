package com.codetea.mediafetch.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class DownloadCancelled(message: String = "已取消") : IOException(message)

/**
 * 统一网络层：按音源隔离 Cookie，统一超时与重定向。
 * 所有方法都是阻塞式实现 + IO 调度器，直接给协程调用。
 */
object Http {
    const val UA_ANDROID =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    const val UA_DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private val clients = HashMap<String, OkHttpClient>()
    private val plain: OkHttpClient by lazy { build(null) }

    private fun build(jar: okhttp3.CookieJar?): OkHttpClient {
        val b = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
        if (jar != null) b.cookieJar(jar)
        return b.build()
    }

    /** 带该音源 Cookie 的客户端 */
    fun client(source: String): OkHttpClient =
        synchronized(clients) { clients.getOrPut(source) { build(Cookies.jar(source)) } }

    /** 不带 Cookie 的客户端（用于拉取游客态页面拿 buvid 等） */
    fun guest(): OkHttpClient = plain

    private fun headersOf(map: Map<String, String>): Headers {
        val b = Headers.Builder()
        map.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) b.add(k, v) }
        return b.build()
    }

    suspend fun text(
        source: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        method: String = "GET",
        form: Map<String, String>? = null,
        json: String? = null,
    ): String = withContext(Dispatchers.IO) {
        val rb = Request.Builder().url(url).headers(headersOf(headers))
        when {
            json != null -> rb.method(method, json.toRequestBody("application/json".toMediaTypeOrNull()))
            form != null -> {
                val fb = FormBody.Builder()
                form.forEach { (k, v) -> fb.add(k, v) }
                rb.method(method, fb.build())
            }
            method != "GET" -> rb.method(method, ByteArray(0).toRequestBody(null))
            else -> rb.get()
        }
        client(source).newCall(rb.build()).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            if (!resp.isSuccessful && body.isEmpty()) {
                throw IOException("HTTP ${resp.code} $url")
            }
            body
        }
    }

    suspend fun get(source: String, url: String, headers: Map<String, String> = emptyMap()): String =
        text(source, url, headers)

    suspend fun postForm(
        source: String,
        url: String,
        form: Map<String, String>,
        headers: Map<String, String> = emptyMap(),
    ): String = text(source, url, headers, method = "POST", form = form)

    /** 不带 Cookie 的一次性请求 */
    suspend fun guestText(url: String, headers: Map<String, String> = emptyMap()): String =
        withContext(Dispatchers.IO) {
            val rb = Request.Builder().url(url).headers(headersOf(headers)).get()
            plain.newCall(rb.build()).execute().use { it.body?.string() ?: "" }
        }

    /**
     * 断点续传下载到本地临时文件。
     * @param onProgress (已下载字节, 总字节或 -1)
     * @return 最终文件字节数
     */
    suspend fun download(
        source: String,
        url: String,
        headers: Map<String, String>,
        target: File,
        onProgress: (Long, Long) -> Unit,
        cancelled: () -> Boolean,
    ): Long = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        val existing = if (target.isFile) target.length() else 0L
        val h = LinkedHashMap(headers)
        if (existing > 0) h["Range"] = "bytes=$existing-"
        val req = Request.Builder().url(url).headers(headersOf(h)).get().build()
        client(source).newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body ?: throw IOException("响应为空")
            val append = existing > 0 && resp.code == 206
            val total = if (body.contentLength() > 0) {
                (if (append) existing else 0L) + body.contentLength()
            } else -1L
            FileOutputStream(target, append).use { out ->
                body.byteStream().use { ins ->
                    val buf = ByteArray(1 shl 16)
                    var done = if (append) existing else 0L
                    while (true) {
                        if (cancelled()) throw DownloadCancelled()
                        val n = ins.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                    out.flush()
                }
            }
            target.length()
        }
    }
}
