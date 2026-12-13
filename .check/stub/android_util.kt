package android.util

object Log {
    const val ERROR: Int = 6
    const val INFO: Int = 4
    fun println(priority: Int, tag: String, msg: String): Int = 0
}
