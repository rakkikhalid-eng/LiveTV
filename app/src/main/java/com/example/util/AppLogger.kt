package com.example.util

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppLogger {
  private const val TAG = "MubasherTV"
  private const val MAX_LINES = 200

  private val timeFormat = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat =
      SimpleDateFormat("HH:mm:ss", Locale.US)
  }

  private val buffer = ArrayDeque<String>(MAX_LINES + 1)
  private val _logs = MutableStateFlow<List<String>>(listOf("[INIT] Mubasher TV ready"))
  val logs: StateFlow<List<String>> = _logs.asStateFlow()

  @Synchronized
  fun log(message: String) {
    val timestamp = timeFormat.get()?.format(Date()) ?: "--:--:--"
    val line = "[$timestamp] $message"
    runCatching { Log.d(TAG, message) }
    if (buffer.size >= MAX_LINES) {
      buffer.removeFirst()
    }
    buffer.addLast(line)
    _logs.value = buffer.toList()
  }

  fun logError(context: String, throwable: Throwable) {
    val stack = throwable.stackTraceToString().lines().take(5).joinToString("\n  ")
    val msg = "ERROR [$context]: ${throwable.javaClass.simpleName}: ${throwable.message ?: "no message"}\n  $stack"
    runCatching { Log.e(TAG, context, throwable) }
    log(msg)
  }

  @Synchronized
  fun clear() {
    buffer.clear()
    buffer.addLast("[CLEARED] Log console reset")
    _logs.value = buffer.toList()
  }
}
