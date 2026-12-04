package com.example.feedback

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.runtime.Stable

@Stable
class SoundFeedbackManager(
  private val isMutedProvider: () -> Boolean,
) {
  private var toneGenerator: ToneGenerator? =
    try {
      ToneGenerator(AudioManager.STREAM_NOTIFICATION, 65)
    } catch (_: Throwable) {
      null
    }

  fun playDestructiveWarning() {
    if (isMutedProvider()) return
    try {
      toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 240)
    } catch (_: Throwable) {
      // Audio playback unavailable on device
    }
  }

  fun playSuccessAck() {
    if (isMutedProvider()) return
    try {
      toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 140)
    } catch (_: Throwable) {
      // Audio playback unavailable on device
    }
  }

  fun playErrorAlert() {
    if (isMutedProvider()) return
    try {
      toneGenerator?.startTone(ToneGenerator.TONE_PROP_NACK, 220)
    } catch (_: Throwable) {
      // Audio playback unavailable on device
    }
  }

  fun release() {
    try {
      toneGenerator?.release()
    } catch (_: Throwable) {
      // Ignore release errors
    } finally {
      toneGenerator = null
    }
  }
}
