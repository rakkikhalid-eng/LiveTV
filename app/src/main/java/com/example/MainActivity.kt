package com.example

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.model.DpadUpDownAction
import com.example.model.OkButtonAction
import com.example.ui.MubasherPlayerScreen
import com.example.ui.MubasherViewModel
import com.example.ui.OsdDialog
import com.example.ui.OsdFocusTarget
import com.example.ui.theme.MubasherTvTheme
import com.example.util.AppLogger

class MainActivity : ComponentActivity() {

  private val viewModel: MubasherViewModel by viewModels()
  private var dpadCenterLongPressHandled = false

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    try {
      enableEdgeToEdge()
    } catch (t: Throwable) {
      AppLogger.logError("MainActivity.enableEdgeToEdge", t)
    }

    try {
      window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } catch (t: Throwable) {
      AppLogger.logError("MainActivity.addFlags", t)
    }

    setContent {
      MubasherTvTheme {
        // Single stable BackHandler for system gesture back on phones; never thrashes OnBackPressedDispatcher
        BackHandler(enabled = true) {
          viewModel.handleBackPress()
        }

        MubasherPlayerScreen(
          viewModel = viewModel,
          onExitApp = { finish() },
          modifier = Modifier.fillMaxSize(),
        )
      }
    }

    try {
      window?.decorView?.post { hideSystemBarsForFullscreenPlayback() }
    } catch (t: Throwable) {
      AppLogger.logError("MainActivity.decorView.post", t)
    }
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) {
      hideSystemBarsForFullscreenPlayback()
    }
  }

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    try {
      // 1-press deterministic Back/Escape everywhere (immune to Compose dialog/LazyColumn focus traps)
      if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
        if (event.action == KeyEvent.ACTION_DOWN) {
          return true
        }
        if (event.action == KeyEvent.ACTION_UP) {
          if (!event.isCanceled) {
            viewModel.handleBackPress()
          }
          return true
        }
      }

      val isCenterKey =
        event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
          event.keyCode == KeyEvent.KEYCODE_ENTER

      if (isCenterKey) {
        if (event.action == KeyEvent.ACTION_DOWN) {
          if (event.repeatCount == 0) {
            dpadCenterLongPressHandled = false
          }
          if ((event.isLongPress || event.repeatCount >= 4) && !dpadCenterLongPressHandled) {
            dpadCenterLongPressHandled = true
            viewModel.toggleDebugLog()
            return true
          }
        } else if (event.action == KeyEvent.ACTION_UP && dpadCenterLongPressHandled) {
          dpadCenterLongPressHandled = false
          return true
        }
      }

      if (event.action == KeyEvent.ACTION_DOWN) {
        val state = viewModel.uiState.value

        if (event.keyCode == KeyEvent.KEYCODE_INFO || event.keyCode == KeyEvent.KEYCODE_MENU) {
          viewModel.toggleDebugLog()
          return true
        }

        // Let modal overlays, dialogs, EPG, Catchup, Settings, Exit Confirmation, Startup Update, and Debug Console handle D-Pad/Back natively
        if (state.isExitConfirmVisible ||
          state.isDebugLogVisible ||
          state.isStartupUpdateDialogVisible ||
          state.activeDialog != OsdDialog.NONE ||
          state.isSettingsVisible ||
          state.isEpgScreenVisible ||
          state.isCatchupScreenVisible ||
          state.isAlJazeeraAccountDialogVisible
        ) {
          return super.dispatchKeyEvent(event)
        }

        val isBottomActionsFocused =
          state.isBottomBarVisible && state.focusRequestTarget == OsdFocusTarget.BOTTOM_BAR_PLAY_PAUSE

        // While Sidebar or Playlist Drawer is open, Compose focus system handles D-Pad smoothly
        if (state.isSidebarVisible) {
          viewModel.resetOsdTimers()
          return super.dispatchKeyEvent(event)
        }

        // Dedicated standalone Catchup VOD player key handling
        if (state.playingCatchupEpisode != null) {
          if (state.isCatchupControlsVisible) {
            viewModel.resetOsdTimers()
          }
          when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
              viewModel.togglePlayPause()
              return true
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
              viewModel.seekPlaybackBy(-15_000L)
              return true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
              viewModel.seekPlaybackBy(+15_000L)
              return true
            }
            KeyEvent.KEYCODE_CHANNEL_UP,
            KeyEvent.KEYCODE_CHANNEL_DOWN -> {
              return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER -> {
              if (!state.isCatchupControlsVisible) {
                viewModel.showCatchupControls()
                return true
              }
              return super.dispatchKeyEvent(event)
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
              if (!state.isCatchupControlsVisible) {
                viewModel.seekPlaybackBy(-15_000L)
                return true
              }
              return super.dispatchKeyEvent(event)
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
              if (!state.isCatchupControlsVisible) {
                viewModel.seekPlaybackBy(+15_000L)
                return true
              }
              return super.dispatchKeyEvent(event)
            }
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN -> {
              if (!state.isCatchupControlsVisible) {
                viewModel.showCatchupControls()
                return true
              }
              return super.dispatchKeyEvent(event)
            }
          }
        }

        // Dedicated standalone DVR Recording Player key handling (separate from Live TV channel switching)
        if (state.playingRecording != null) {
          if (state.isRecordingControlsVisible) {
            viewModel.resetOsdTimers()
          }
          when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
              viewModel.togglePlayPause()
              return true
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
              viewModel.seekPlaybackBy(-15_000L)
              return true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
              viewModel.seekPlaybackBy(+15_000L)
              return true
            }
            KeyEvent.KEYCODE_CHANNEL_UP,
            KeyEvent.KEYCODE_CHANNEL_DOWN -> {
              return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER -> {
              if (!state.isRecordingControlsVisible) {
                viewModel.showRecordingControls()
                return true
              }
              return super.dispatchKeyEvent(event)
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
              if (!state.isRecordingControlsVisible) {
                viewModel.seekPlaybackBy(-15_000L)
                return true
              }
              return super.dispatchKeyEvent(event)
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
              if (!state.isRecordingControlsVisible) {
                viewModel.seekPlaybackBy(+15_000L)
                return true
              }
              return super.dispatchKeyEvent(event)
            }
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN -> {
              if (!state.isRecordingControlsVisible) {
                viewModel.showRecordingControls()
                return true
              }
              return super.dispatchKeyEvent(event)
            }
          }
        }

        // While Bottom InfoBar quick actions are actively focused, DPAD_UP moves to the timeshift
        // seekbar when available (or dismisses the BottomBar otherwise).
        val hasDvrTimeshift =
          state.playbackProgress.isSeekable &&
            state.playbackProgress.durationMs >= com.example.config.AppConstants.MIN_TIMESHIFT_WINDOW_MS
        if (isBottomActionsFocused) {
          viewModel.resetOsdTimers()
          if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP && !hasDvrTimeshift) {
            viewModel.hideBottomBar()
            return true
          }
          return super.dispatchKeyEvent(event)
        }

        // When the Playback Error / Geo-Blocked overlay card is visible, let Compose D-Pad
        // navigate between Retry / Next Channel / Channels / Network Settings buttons, while
        // dedicated CH+/CH- keys still zap immediately.
        if (state.playbackStatus is com.example.player.PlaybackStatus.Error &&
          !state.isBottomBarVisible
        ) {
          when (event.keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP -> {
              viewModel.nextChannel()
              return true
            }
            KeyEvent.KEYCODE_CHANNEL_DOWN -> {
              viewModel.previousChannel()
              return true
            }
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
              return super.dispatchKeyEvent(event)
            }
          }
        }

        // Screen is completely empty ONLY when no overlay (including BottomInfoBar) is on screen
        val isScreenCompletelyEmpty =
          !state.isBottomBarVisible &&
            !state.isSidebarVisible &&
            !state.isPlaylistDrawerVisible &&
            !state.isEpgScreenVisible &&
            !state.isSettingsVisible &&
            !state.isDebugLogVisible &&
            !state.isExitConfirmVisible &&
            !state.isStartupUpdateDialogVisible &&
            state.activeDialog == OsdDialog.NONE

        val remotePrefs = state.remotePreferences
        when (event.keyCode) {
          KeyEvent.KEYCODE_CHANNEL_UP -> {
            viewModel.nextChannel()
            return true
          }
          KeyEvent.KEYCODE_CHANNEL_DOWN -> {
            viewModel.previousChannel()
            return true
          }
          KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
          KeyEvent.KEYCODE_MEDIA_PLAY,
          KeyEvent.KEYCODE_MEDIA_PAUSE -> {
            viewModel.togglePlayPause()
            return true
          }
          KeyEvent.KEYCODE_MEDIA_REWIND -> {
            viewModel.seekPlaybackBy(-30_000L)
            return true
          }
          KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
            viewModel.seekPlaybackBy(+30_000L)
            return true
          }
          KeyEvent.KEYCODE_DPAD_LEFT -> {
            viewModel.openChannelSidebar()
            return true
          }
          KeyEvent.KEYCODE_DPAD_RIGHT -> {
            // Strictly open EPG ONLY when the screen is completely empty!
            if (isScreenCompletelyEmpty) {
              viewModel.openEpgScreen()
            } else if (state.isBottomBarVisible) {
              viewModel.openBottomBar(focusActions = true)
            }
            return true
          }
          KeyEvent.KEYCODE_DPAD_CENTER,
          KeyEvent.KEYCODE_ENTER -> {
            when (remotePrefs.okAction) {
              OkButtonAction.SHOW_INFO_BAR -> viewModel.openBottomBar(focusActions = true)
              OkButtonAction.OPEN_CHANNEL_LIST -> viewModel.openChannelSidebar()
            }
            return true
          }
          KeyEvent.KEYCODE_DPAD_UP -> {
            when (remotePrefs.upDownAction) {
              DpadUpDownAction.PREV_NEXT -> viewModel.previousChannel()
              DpadUpDownAction.NEXT_PREV -> viewModel.nextChannel()
              DpadUpDownAction.OPEN_CHANNEL_LIST -> viewModel.openChannelSidebar()
            }
            return true
          }
          KeyEvent.KEYCODE_DPAD_DOWN -> {
            when (remotePrefs.upDownAction) {
              DpadUpDownAction.PREV_NEXT -> viewModel.nextChannel()
              DpadUpDownAction.NEXT_PREV -> viewModel.previousChannel()
              DpadUpDownAction.OPEN_CHANNEL_LIST -> viewModel.openChannelSidebar()
            }
            return true
          }
        }
      }
    } catch (t: Throwable) {
      AppLogger.logError("MainActivity.dispatchKeyEvent", t)
    }
    return super.dispatchKeyEvent(event)
  }

  private fun hideSystemBarsForFullscreenPlayback() {
    try {
      val decorView = window?.decorView ?: return
      val controller = WindowCompat.getInsetsController(window, decorView)
      controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      controller.hide(WindowInsetsCompat.Type.systemBars())
    } catch (t: Throwable) {
      AppLogger.logError("hideSystemBarsForFullscreenPlayback", t)
    }
  }
}
