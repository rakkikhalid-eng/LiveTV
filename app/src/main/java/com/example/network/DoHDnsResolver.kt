package com.example.network

import com.example.util.AppLogger
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Zero-dependency RFC 8484 DNS-over-HTTPS (DoH) implementation backed by OkHttp,
 * supporting DNS.SB (unfiltered), Cloudflare, Google, and Quad9 with hardcoded bootstrap IPs
 * to avoid circular DNS lookups and automatic fallback to [Dns.SYSTEM].
 */
object DynamicDohDns : Dns {
  private const val TYPE_A = 1
  private const val TYPE_AAAA = 28
  private const val CLASS_IN = 1
  private const val MIN_TTL_SECONDS = 45L
  private const val MAX_TTL_SECONDS = 3600L

  private val DNS_MESSAGE_MEDIA_TYPE = "application/dns-message".toMediaType()

  private data class CacheEntry(
    val addresses: List<InetAddress>,
    val expiresAtMs: Long,
  )

  private val cache = ConcurrentHashMap<String, CacheEntry>()

  private val bootstrapDns =
    object : Dns {
      override fun lookup(hostname: String): List<InetAddress> {
        val provider =
          DohProvider.entries.firstOrNull {
            it.bootstrapHost.equals(hostname, ignoreCase = true)
          }
        if (provider != null && provider.bootstrapIps.isNotEmpty()) {
          val parsed =
            provider.bootstrapIps.mapNotNull { ip ->
              runCatching { InetAddress.getByName(ip) }.getOrNull()
            }
          if (parsed.isNotEmpty()) return parsed
        }
        return Dns.SYSTEM.lookup(hostname)
      }
    }

  private val dohHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .dns(bootstrapDns)
      .connectTimeout(3, TimeUnit.SECONDS)
      .readTimeout(4, TimeUnit.SECONDS)
      .callTimeout(5, TimeUnit.SECONDS)
      .build()
  }

  fun clearCache() {
    cache.clear()
  }

  override fun lookup(hostname: String): List<InetAddress> {
    val cleanHost = hostname.trim().lowercase(Locale.US)
    if (cleanHost.isEmpty()) throw UnknownHostException("Empty hostname")

    // IP literals resolve immediately without DoH query
    if (isIpLiteral(cleanHost)) {
      return listOf(InetAddress.getByName(cleanHost))
    }

    val provider = NetworkRuntimeConfig.get().dohProvider
    if (provider == DohProvider.SYSTEM || provider.dohEndpointUrl.isBlank()) {
      return Dns.SYSTEM.lookup(hostname)
    }

    // Never recurse on DoH provider bootstrap hosts
    if (provider.bootstrapHost.equals(cleanHost, ignoreCase = true)) {
      return bootstrapDns.lookup(hostname)
    }

    val cacheKey = "${provider.key}:$cleanHost"
    val now = System.currentTimeMillis()
    val cached = cache[cacheKey]
    if (cached != null && now < cached.expiresAtMs && cached.addresses.isNotEmpty()) {
      return cached.addresses
    }

    val dohResolved = resolveViaDoh(cleanHost, provider)
    if (dohResolved.first.isNotEmpty()) {
      val ttlMs = dohResolved.second.coerceIn(MIN_TTL_SECONDS, MAX_TTL_SECONDS) * 1000L
      cache[cacheKey] = CacheEntry(dohResolved.first, now + ttlMs)
      return dohResolved.first
    }

    // Graceful fallback to system DNS so playback never breaks if DoH endpoint is blocked
    return Dns.SYSTEM.lookup(hostname)
  }

  private fun resolveViaDoh(
    hostname: String,
    provider: DohProvider,
  ): Pair<List<InetAddress>, Long> {
    val ipv4 = queryRecordType(hostname, TYPE_A, provider)
    val ipv6 =
      if (ipv4.first.isEmpty()) {
        queryRecordType(hostname, TYPE_AAAA, provider)
      } else {
        emptyList<InetAddress>() to MAX_TTL_SECONDS
      }
    val combined = (ipv4.first + ipv6.first).distinctBy { it.hostAddress }
    val minTtl = minOf(ipv4.second, ipv6.second).coerceAtLeast(MIN_TTL_SECONDS)
    return combined to minTtl
  }

  private fun queryRecordType(
    hostname: String,
    recordType: Int,
    provider: DohProvider,
  ): Pair<List<InetAddress>, Long> {
    return try {
      val wireQuery = buildDnsWireQuery(hostname, recordType)
      val request =
        Request.Builder()
          .url(provider.dohEndpointUrl)
          .header("Accept", "application/dns-message")
          .post(wireQuery.toRequestBody(DNS_MESSAGE_MEDIA_TYPE))
          .build()

      dohHttpClient.newCall(request).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList<InetAddress>() to MIN_TTL_SECONDS
        val body = resp.body?.bytes() ?: return emptyList<InetAddress>() to MIN_TTL_SECONDS
        parseDnsWireResponse(body, expectedType = recordType)
      }
    } catch (t: Throwable) {
      AppLogger.log("DoH fallback (${provider.key}) for $hostname: ${t.message}")
      emptyList<InetAddress>() to MIN_TTL_SECONDS
    }
  }

  internal fun buildDnsWireQuery(
    hostname: String,
    recordType: Int = TYPE_A,
    transactionId: Int = 0x1A2B,
  ): ByteArray {
    val out = ByteArrayOutputStream(64)
    // Header: ID, Flags (RD=1 -> 0x0100), QDCOUNT=1, ANCOUNT=0, NSCOUNT=0, ARCOUNT=0
    out.write((transactionId ushr 8) and 0xFF)
    out.write(transactionId and 0xFF)
    out.write(0x01)
    out.write(0x00)
    out.write(0x00)
    out.write(0x01)
    out.write(0x00)
    out.write(0x00)
    out.write(0x00)
    out.write(0x00)
    out.write(0x00)
    out.write(0x00)

    hostname.trim().trimEnd('.').split('.').forEach { rawLabel ->
      val labelBytes = rawLabel.toByteArray(Charsets.US_ASCII)
      if (labelBytes.isNotEmpty() && labelBytes.size <= 63) {
        out.write(labelBytes.size)
        out.write(labelBytes)
      }
    }
    out.write(0x00) // Root label terminator
    // QTYPE
    out.write((recordType ushr 8) and 0xFF)
    out.write(recordType and 0xFF)
    // QCLASS = IN (1)
    out.write((CLASS_IN ushr 8) and 0xFF)
    out.write(CLASS_IN and 0xFF)
    return out.toByteArray()
  }

  internal fun parseDnsWireResponse(
    packet: ByteArray,
    expectedType: Int? = null,
  ): Pair<List<InetAddress>, Long> {
    if (packet.size < 12) return emptyList<InetAddress>() to MIN_TTL_SECONDS
    val flags = readUInt16(packet, 2)
    val rcode = flags and 0x0F
    if (rcode != 0) return emptyList<InetAddress>() to MIN_TTL_SECONDS

    val qdCount = readUInt16(packet, 4)
    val anCount = readUInt16(packet, 6)
    var offset = 12

    // Skip Question section
    for (q in 0 until qdCount) {
      offset = skipDnsName(packet, offset)
      if (offset < 0 || offset + 4 > packet.size) {
        return emptyList<InetAddress>() to MIN_TTL_SECONDS
      }
      offset += 4 // QTYPE + QCLASS
    }

    val addresses = ArrayList<InetAddress>(anCount.coerceAtLeast(1))
    var minTtl = MAX_TTL_SECONDS

    for (a in 0 until anCount) {
      offset = skipDnsName(packet, offset)
      if (offset < 0 || offset + 10 > packet.size) break
      val rrType = readUInt16(packet, offset)
      val rrClass = readUInt16(packet, offset + 2)
      val ttl = readUInt32(packet, offset + 4).coerceAtLeast(MIN_TTL_SECONDS)
      val rdLength = readUInt16(packet, offset + 8)
      offset += 10
      if (offset + rdLength > packet.size) break

      if (rrClass == CLASS_IN && (expectedType == null || rrType == expectedType)) {
        if (rrType == TYPE_A && rdLength == 4) {
          val raw = packet.copyOfRange(offset, offset + 4)
          runCatching { Inet4Address.getByAddress(raw) }.getOrNull()?.let { addr ->
            addresses.add(addr)
            minTtl = minOf(minTtl, ttl)
          }
        } else if (rrType == TYPE_AAAA && rdLength == 16) {
          val raw = packet.copyOfRange(offset, offset + 16)
          runCatching { Inet6Address.getByAddress(raw) }.getOrNull()?.let { addr ->
            addresses.add(addr)
            minTtl = minOf(minTtl, ttl)
          }
        }
      }
      offset += rdLength
    }

    return addresses to minTtl
  }

  private fun skipDnsName(packet: ByteArray, startOffset: Int): Int {
    var pos = startOffset
    var steps = 0
    while (pos < packet.size && steps < 128) {
      val len = packet[pos].toInt() and 0xFF
      if (len == 0) return pos + 1
      if ((len and 0xC0) == 0xC0) {
        return if (pos + 2 <= packet.size) pos + 2 else -1
      }
      pos += 1 + len
      steps += 1
    }
    return -1
  }

  private fun readUInt16(data: ByteArray, offset: Int): Int =
    ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

  private fun readUInt32(data: ByteArray, offset: Int): Long =
    ((data[offset].toLong() and 0xFFL) shl 24) or
      ((data[offset + 1].toLong() and 0xFFL) shl 16) or
      ((data[offset + 2].toLong() and 0xFFL) shl 8) or
      (data[offset + 3].toLong() and 0xFFL)

  private fun isIpLiteral(host: String): Boolean {
    if (host.contains(":")) return true // IPv6 literal
    val parts = host.split('.')
    if (parts.size != 4) return false
    return parts.all { p ->
      val num = p.toIntOrNull() ?: return@all false
      num in 0..255
    }
  }
}
