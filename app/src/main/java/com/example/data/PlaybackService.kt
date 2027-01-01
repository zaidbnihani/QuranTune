package com.example.data

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import android.widget.Toast
import android.content.Intent
import com.example.data.QuranDatabase
import com.example.sendQuranNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()
            
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!MultiRoomAudioManager.hasConnectedReceivers()) return
                if (MultiRoomAudioManager.role.value == MultiRoomRole.HOTSPOT_RECEIVER &&
                    !MultiRoomAudioManager.hasConnectedReceivers()
                ) return
                if (QuranAudioPlayer.isExternalAutoBroadcastSuppressed()) return
                if (player.mediaItemCount == 0) return
                val posMs = player.currentPosition.coerceAtLeast(0L)
                if (playWhenReady) {
                    MultiRoomAudioManager.broadcastResumeIfPrimary(posMs)
                } else {
                    MultiRoomAudioManager.broadcastPauseIfPrimary(posMs)
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: androidx.media3.common.Player.PositionInfo,
                newPosition: androidx.media3.common.Player.PositionInfo,
                reason: Int
            ) {
                if (reason != androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK) return
                if (!MultiRoomAudioManager.hasConnectedReceivers()) return
                if (QuranAudioPlayer.isExternalAutoBroadcastSuppressed()) return
                val posMs = newPosition.positionMs.coerceAtLeast(0L)
                MultiRoomAudioManager.broadcastSeekIfPrimary(posMs, player.playWhenReady)
            }
        })
            
        mediaSession = MediaSession.Builder(this, player).build()

        // Start MQTT Service if not started
        try {
            androidx.core.content.ContextCompat.startForegroundService(this, Intent(this, MqttService::class.java))
        } catch (e: Exception) {
            android.util.Log.e("PlaybackService", "Failed to start MqttService from background", e)
        }

        // Start real-time sync listeners in the service
        SyncManager.startListening(this)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession?.player?.release()
        mediaSession?.release()
        super.onDestroy()
    }
}
