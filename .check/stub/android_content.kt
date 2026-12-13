package android.content

interface SharedPreferences {
    interface Editor {
        fun putString(key: String, value: String?): Editor
        fun putBoolean(key: String, value: Boolean): Editor
        fun putInt(key: String, value: Int): Editor
        fun remove(key: String): Editor
        fun apply()
        fun commit(): Boolean
    }

    fun getString(key: String, defValue: String?): String?
    fun getBoolean(key: String, defValue: Boolean): Boolean
    fun getInt(key: String, defValue: Int): Int
    fun edit(): Editor
}

open class Context {
    companion object {
        const val MODE_PRIVATE: Int = 0
    }

    fun getSharedPreferences(name: String, mode: Int): SharedPreferences = TODO()
    val applicationContext: Context get() = this
    fun getExternalFilesDir(type: String?): java.io.File = TODO()
    val filesDir: java.io.File get() = TODO()
    val contentResolver: android.content.ContentResolver get() = TODO()
}

class ContentResolver {
    fun openOutputStream(uri: android.net.Uri, mode: String): java.io.OutputStream? = null
}
