package com.example.network

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe in-memory session CookieJar so broadcaster/Dailymotion session cookies
 * captured during metadata & page fetches are forwarded automatically to HLS manifests & segments.
 */
class PersistentSessionCookieJar : CookieJar {
  private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

  override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
    if (cookies.isEmpty()) return
    val hostKey = rootKeyFor(url.host)
    val list = store.getOrPut(hostKey) { mutableListOf() }
    synchronized(list) {
      val now = System.currentTimeMillis()
      list.removeAll { existing ->
        existing.expiresAt <= now || cookies.any { incoming ->
          incoming.name == existing.name && incoming.domain == existing.domain && incoming.path == existing.path
        }
      }
      cookies.filterTo(list) { it.expiresAt > now }
    }
  }

  override fun loadForRequest(url: HttpUrl): List<Cookie> {
    val hostKey = rootKeyFor(url.host)
    val list = store[hostKey] ?: return emptyList()
    val now = System.currentTimeMillis()
    synchronized(list) {
      list.removeAll { it.expiresAt <= now }
      return list.filter { it.matches(url) }
    }
  }

  fun clear() {
    store.clear()
  }

  private fun rootKeyFor(host: String): String {
    val clean = host.trim().lowercase()
    val parts = clean.split('.').filter { it.isNotBlank() }
    return if (parts.size >= 2) "${parts[parts.size - 2]}.${parts.last()}" else clean
  }
}
