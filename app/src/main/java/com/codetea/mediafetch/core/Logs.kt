package com.codetea.mediafetch.core

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 内存环形日志，供 UI 的任务页查看排错信息 */
object Logs {
    private const val TAG = "MediaFetch"
    private const val MAX = 300
    private val buf = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.CHINA)

    private val _lines = MutableLiveData<List<String>>(emptyList())
    val lines: LiveData<List<String>> = _lines

    @Synchronized
    private fun add(level: String, msg: String) {
        val line = "${fmt.format(Date())} $level $msg"
        Log.println(if (level == "E") Log.ERROR else Log.INFO, TAG, msg)
        buf.addLast(line)
        while (buf.size > MAX) buf.removeFirst()
        _lines.postValue(buf.toList())
    }

    fun d(msg: String) = add("D", msg)
    fun i(msg: String) = add("I", msg)
    fun w(msg: String) = add("W", msg)
    fun e(msg: String) = add("E", msg)

    @Synchronized
    fun snapshot(): List<String> = buf.toList()

    @Synchronized
    fun clear() {
        buf.clear()
        _lines.postValue(emptyList())
    }

    fun tail(): String = snapshot().takeLast(24).joinToString("\n")
}
