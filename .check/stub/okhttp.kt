package okhttp3

import java.io.Closeable

class HttpUrl {
    class Builder(url: String) {
        fun build(): HttpUrl = HttpUrl()
    }
}

class Cookie {
    val domain: String = ""
    val path: String = "/"
    val name: String = ""
    val value: String = ""
    val expiresAt: Long = 0L
    val secure: Boolean = false
    val httpOnly: Boolean = false
    val hostOnly: Boolean = false

    fun matches(url: HttpUrl): Boolean = false

    class Builder {
        fun domain(domain: String): Builder = this
        fun path(path: String): Builder = this
        fun name(name: String): Builder = this
        fun value(value: String): Builder = this
        fun expiresAt(expiresAt: Long): Builder = this
        fun secure(): Builder = this
        fun httpOnly(): Builder = this
        fun hostOnlyDomain(domain: String): Builder = this
        fun build(): Cookie = Cookie()
    }
}

interface CookieJar {
    fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>)
    fun loadForRequest(url: HttpUrl): List<Cookie>
}

class Headers {
    class Builder {
        fun add(name: String, value: String): Builder = this
        fun build(): Headers = Headers()
    }
}

open class RequestBody

class MediaType {
    companion object
}

fun String.toMediaTypeOrNull(): MediaType? = null

class FormBody : RequestBody() {
    class Builder {
        fun add(name: String, value: String): Builder = this
        fun build(): FormBody = FormBody()
    }
}

class Request {
    class Builder {
        fun url(url: String): Builder = this
        fun url(url: HttpUrl): Builder = this
        fun headers(headers: Headers): Builder = this
        fun get(): Builder = this
        fun method(method: String, body: RequestBody?): Builder = this
        fun build(): Request = Request()
    }
}

class ResponseBody {
    fun string(): String = ""
    fun byteStream(): java.io.InputStream = java.io.ByteArrayInputStream(ByteArray(0))
    fun contentLength(): Long = -1L
}

class Response : Closeable {
    val code: Int = 200
    val isSuccessful: Boolean = false
    val body: ResponseBody? = null
    override fun close() {}
}

class Call {
    fun execute(): Response = Response()
    fun cancel() {}
}

class OkHttpClient {
    class Builder {
        fun connectTimeout(duration: Long, unit: java.util.concurrent.TimeUnit): Builder = this
        fun readTimeout(duration: Long, unit: java.util.concurrent.TimeUnit): Builder = this
        fun writeTimeout(duration: Long, unit: java.util.concurrent.TimeUnit): Builder = this
        fun callTimeout(duration: Long, unit: java.util.concurrent.TimeUnit): Builder = this
        fun retryOnConnectionFailure(retry: Boolean): Builder = this
        fun cookieJar(jar: CookieJar): Builder = this
        fun build(): OkHttpClient = OkHttpClient()
    }

    fun newCall(request: Request): Call = Call()
}
