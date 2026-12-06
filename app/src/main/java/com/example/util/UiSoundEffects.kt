package com.example.util

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Ultra-lightweight synthesized UI focus sound for smooth TV remote & channel list navigation.
 * Generates a soft damped tone once into app cache and plays via SoundPool with zero main-thread blocking.
 */
object UiSoundEffects {
  @Volatile
  private var enabled: Boolean = true

  @Volatile
  private var initialized: Boolean = false

  @Volatile
  private var soundPool: SoundPool? = null

  @Volatile
  private var focusTickSoundId: Int = 0

  @Volatile
  private var lastPlayedAtMs: Long = 0L

  private const val MIN_INTERVAL_MS = 45L
  private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  fun setEnabled(isEnabled: Boolean) {
    enabled = isEnabled
  }

  fun isEnabled(): Boolean = enabled

  fun warmUp(context: Context) {
    if (initialized) return
    val appCtx = context.applicationContext
    initScope.launch {
      initSync(appCtx)
    }
  }

  @Synchronized
  private fun initSync(appContext: Context) {
    if (initialized) return
    initialized = true
    runCatching {
      val wavFile = File(appContext.cacheDir, "ui_focus_soft_tick_v2.wav")
      if (!wavFile.exists() || wavFile.length() < 100L) {
        val wavBytes = buildSoftFocusTickWav()
        FileOutputStream(wavFile).use { out ->
          out.write(wavBytes)
          out.flush()
        }
      }
      val attrs =
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build()
      val pool =
        SoundPool.Builder()
          .setMaxStreams(2)
          .setAudioAttributes(attrs)
          .build()
      val id = pool.load(wavFile.absolutePath, 1)
      soundPool = pool
      focusTickSoundId = id
    }.onFailure { err ->
      AppLogger.logError("UiSoundEffects.initSync", err)
    }
  }

  fun playFocusTick(context: Context? = null) {
    if (!enabled) return
    val now = System.currentTimeMillis()
    if (now - lastPlayedAtMs < MIN_INTERVAL_MS) return
    lastPlayedAtMs = now

    if (!initialized && context != null) {
      warmUp(context)
      return
    }
    val pool = soundPool ?: return
    val id = focusTickSoundId
    if (id <= 0) return
    runCatching {
      pool.play(id, 0.85f, 0.85f, 1, 0, 1.0f)
    }
  }

  internal fun buildSoftFocusTickWav(): ByteArray {
    val sampleRate = 22050
    val durationMs = 30
    val numSamples = (sampleRate * durationMs) / 1000
    val pcmBytes = ByteArray(numSamples * 2)

    var phase = 0.0
    for (i in 0 until numSamples) {
      val t = i.toDouble() / sampleRate.toDouble()
      val progress = i.toDouble() / numSamples.toDouble()
      // Soft wooden/glass marimba-like click: smooth pitch glide 680Hz -> 490Hz with fast attack & smooth decay
      val freq = 680.0 - 190.0 * progress
      phase += (2.0 * PI * freq) / sampleRate.toDouble()
      val attack = if (progress < 0.08) progress / 0.08 else 1.0
      val decay = exp(-progress * 6.0)
      val fundamental = sin(phase)
      val harmonic = 0.20 * sin(phase * 2.0) * exp(-progress * 10.0)
      val sample = ((fundamental + harmonic) * attack * decay * 0.85 * Short.MAX_VALUE)
        .toInt()
        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
      pcmBytes[i * 2] = (sample and 0xFF).toByte()
      pcmBytes[i * 2 + 1] = ((sample ushr 8) and 0xFF).toByte()
    }

    val out = ByteArrayOutputStream(44 + pcmBytes.size)
    fun writeIntLe(v: Int) {
      out.write(v and 0xFF)
      out.write((v ushr 8) and 0xFF)
      out.write((v ushr 16) and 0xFF)
      out.write((v ushr 24) and 0xFF)
    }
    fun writeShortLe(v: Int) {
      out.write(v and 0xFF)
      out.write((v ushr 8) and 0xFF)
    }

    val byteRate = sampleRate * 2
    out.write("RIFF".toByteArray(Charsets.US_ASCII))
    writeIntLe(36 + pcmBytes.size)
    out.write("WAVE".toByteArray(Charsets.US_ASCII))
    out.write("fmt ".toByteArray(Charsets.US_ASCII))
    writeIntLe(16) // PCM chunk size
    writeShortLe(1) // PCM format
    writeShortLe(1) // Mono
    writeIntLe(sampleRate)
    writeIntLe(byteRate)
    writeShortLe(2) // Block align
    writeShortLe(16) // Bits per sample
    out.write("data".toByteArray(Charsets.US_ASCII))
    writeIntLe(pcmBytes.size)
    out.write(pcmBytes)
    return out.toByteArray()
  }
}
