package com.example.dynamicisland.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.dynamicisland.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class VolumeRemoteService : Service() {

    companion object {
        private const val CHANNEL_ID = "volume_remote_channel"
        private const val NOTIF_ID = 2002
        private const val PREFS = "vol_control_prefs"
        private const val KEY_IP = "LAPTOP_IP"
        private const val KEY_PORT = "LAPTOP_PORT"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, VolumeRemoteService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, VolumeRemoteService::class.java))
        }

        fun getSavedIp(context: Context): String {
            return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_IP, "192.168.0.105") ?: "192.168.0.105"
        }

        fun getSavedPort(context: Context): Int {
            return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_PORT, 15234)
        }

        fun saveTarget(context: Context, ip: String, port: Int) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_IP, ip.trim())
                .putInt(KEY_PORT, port)
                .apply()
        }

        fun sendCommand(context: Context, action: String) {
            val ip = getSavedIp(context)
            val port = getSavedPort(context)
            if (ip.isBlank()) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(context.applicationContext, "Error: No IP Address set!", Toast.LENGTH_SHORT).show()
                }
                return
            }
            thread {
                try {
                    val url = URL("http://$ip:$port/cmd?action=$action")
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 3000
                        readTimeout = 3000
                    }
                    val code = conn.responseCode
                    conn.disconnect()
                    Handler(Looper.getMainLooper()).post {
                        val msg = if (code == 200) "Success: Sent $action to Laptop!" else "Failed: Laptop returned $code"
                        Toast.makeText(context.applicationContext, msg, Toast.LENGTH_SHORT).show()
                    }
                } catch (_: Exception) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(context.applicationContext, "Error: Could not reach Laptop ($ip:$port)", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        fun openRadioInfo(context: Context) {
            val intents = listOf(
                Intent().setClassName("com.android.phone", "com.android.phone.settings.RadioInfo"),
                Intent().setClassName("com.android.settings", "com.android.settings.RadioInfo"),
                Intent(Settings.ACTION_DATA_ROAMING_SETTINGS),
                Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS)
            )
            for (intent in intents) {
                try {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    return
                } catch (_: Exception) {
                }
            }
        }

        fun openMobileNetworkSettings(context: Context) {
            val intents = listOf(
                Intent(Settings.ACTION_DATA_ROAMING_SETTINGS),
                Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
                Intent(Settings.ACTION_WIRELESS_SETTINGS)
            )
            for (intent in intents) {
                try {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    return
                } catch (_: Exception) {
                }
            }
        }
    }

    private var mediaSession: MediaSession? = null
    private var audioTrack: AudioTrack? = null
    private var lastActionTime = 0L

    override fun onCreate() {
        super.onCreate()
        _isRunning.value = true
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification())
        playSilence()
        setupMediaSession()
    }

    private fun playSilence() {
        try {
            val sampleRate = 44100
            val minSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            audioTrack?.play()
            thread {
                val silence = ShortArray(minSize)
                while (audioTrack?.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    audioTrack?.write(silence, 0, silence.size)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun setupMediaSession() {
        val session = MediaSession(this, "VolumeRemoteSession")
        session.setPlaybackState(
            PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
                .build()
        )
        val provider = object : VolumeProvider(VOLUME_CONTROL_RELATIVE, 100, 50) {
            override fun onAdjustVolume(direction: Int) {
                val now = System.currentTimeMillis()
                if (now - lastActionTime < 500L) return
                lastActionTime = now
                if (direction > 0) {
                    sendCommand(this@VolumeRemoteService, "start")
                } else if (direction < 0) {
                    sendCommand(this@VolumeRemoteService, "stop")
                }
            }
        }
        session.setPlaybackToRemote(provider)
        session.isActive = true
        mediaSession = session
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        try {
            audioTrack?.stop()
            audioTrack?.release()
        } catch (_: Exception) {
        }
        audioTrack = null
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (_: Exception) {
        }
        mediaSession = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Volume Remote Control",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Volume Remote Active")
            .setContentText("Volume Up = Start • Volume Down = Stop")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .build()
    }
}
