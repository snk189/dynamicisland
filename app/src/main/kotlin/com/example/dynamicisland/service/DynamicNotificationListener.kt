package com.example.dynamicisland.service

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.model.CallActivity
import com.example.dynamicisland.model.MediaCustomAction
import com.example.dynamicisland.model.MusicActivity
import com.example.dynamicisland.model.NotificationActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DynamicNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private var positionTickerJob: Job? = null

    private val listenerComponent by lazy {
        ComponentName(this, DynamicNotificationListener::class.java)
    }

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            updateActiveMediaController(controllers.orEmpty())
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publishCurrentMedia()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publishCurrentMedia()
        }

        override fun onSessionDestroyed() {
            activeController = null
            IslandRepository.updateMusic(null)
        }
    }

    override fun onCreate() {
        super.onCreate()
        IslandRepository.init(this)
        wireRepositoryCallbacks()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        IslandRepository.init(this)
        wireRepositoryCallbacks()
        initMediaSessionTracking()
        scanExistingNotifications()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        positionTickerJob?.cancel()
        try {
            activeController?.unregisterCallback(controllerCallback)
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
        try {
            activeController?.unregisterCallback(controllerCallback)
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
        }
    }

    private fun wireRepositoryCallbacks() {
        IslandRepository.onMediaPlayPause = {
            val ctrl = activeController
            if (ctrl != null) {
                val state = ctrl.playbackState?.state
                if (state == PlaybackState.STATE_PLAYING) {
                    ctrl.transportControls.pause()
                } else {
                    ctrl.transportControls.play()
                }
            } else {
                // Toggle simulated music if active
                val sim = IslandRepository.uiState.value.music
                if (sim != null) {
                    IslandRepository.updateMusic(sim.copy(isPlaying = !sim.isPlaying))
                }
            }
        }
        IslandRepository.onMediaNext = {
            val ctrl = activeController
            if (ctrl != null) {
                ctrl.transportControls.skipToNext()
            } else {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            }
        }
        IslandRepository.onMediaPrevious = {
            val ctrl = activeController
            if (ctrl != null) {
                ctrl.transportControls.skipToPrevious()
            } else {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            }
        }
        IslandRepository.onMediaSeekTo = { posMs ->
            activeController?.transportControls?.seekTo(posMs)
        }
        IslandRepository.onMediaCustomAction = { action, extras ->
            activeController?.transportControls?.sendCustomAction(action, extras)
        }
        IslandRepository.onMediaToggleLike = { liked ->
            activeController?.transportControls?.setRating(Rating.newHeartRating(liked))
        }
        IslandRepository.onOpenApp = { pkg ->
            try {
                val launch = packageManager.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launch)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun dispatchMediaKey(keyCode: Int) {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        } catch (_: Exception) {
        }
    }

    private fun initMediaSessionTracking() {
        try {
            val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            mediaSessionManager = msm
            msm.addOnActiveSessionsChangedListener(sessionsChangedListener, listenerComponent)
            updateActiveMediaController(msm.getActiveSessions(listenerComponent))
        } catch (_: SecurityException) {
        }
    }

    private fun updateActiveMediaController(controllers: List<MediaController>) {
        val eligible = controllers.filter { ctrl ->
            !IslandRepository.isAppMuted(ctrl.packageName) &&
                IslandRepository.isNotifAllowed(ctrl.packageName)
        }
        val preferred = eligible.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: eligible.firstOrNull()

        if (preferred?.sessionToken == activeController?.sessionToken) {
            publishCurrentMedia()
            return
        }

        try {
            activeController?.unregisterCallback(controllerCallback)
        } catch (_: Exception) {
        }
        activeController = preferred
        if (preferred != null) {
            try {
                preferred.registerCallback(controllerCallback)
            } catch (_: Exception) {
            }
            publishCurrentMedia()
        } else {
            positionTickerJob?.cancel()
            IslandRepository.updateMusic(null)
        }
    }

    private fun publishCurrentMedia() {
        val ctrl = activeController ?: return
        if (IslandRepository.isAppMuted(ctrl.packageName) ||
            !IslandRepository.isNotifAllowed(ctrl.packageName)
        ) {
            IslandRepository.updateMusic(null)
            return
        }

        val state = ctrl.playbackState
        val meta = ctrl.metadata
        val playbackCode = state?.state ?: PlaybackState.STATE_NONE
        if (playbackCode == PlaybackState.STATE_STOPPED || playbackCode == PlaybackState.STATE_NONE) {
            positionTickerJob?.cancel()
            IslandRepository.updateMusic(null)
            return
        }

        val isPlaying = playbackCode == PlaybackState.STATE_PLAYING
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: "Playing Media"
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: getAppLabel(ctrl.packageName)
        val art = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val basePos = state?.position ?: 0L
        val elapsedSinceUpdate = if (isPlaying && state != null && state.lastPositionUpdateTime > 0L) {
            ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
        } else {
            0L
        }
        val position = (basePos + elapsedSinceUpdate).coerceAtLeast(0L)
        val accent = IslandRepository.extractAccentColor(art)
        val isLiked = meta?.getRating(MediaMetadata.METADATA_KEY_USER_RATING)?.hasHeart() == true ||
            meta?.getRating(MediaMetadata.METADATA_KEY_RATING)?.hasHeart() == true

        val customActions = state?.customActions.orEmpty().take(3).map { ca ->
            MediaCustomAction(
                action = ca.action,
                name = ca.name?.toString().orEmpty(),
                icon = extractCustomActionIcon(ctrl.packageName, ca.icon),
                extras = ca.extras
            )
        }

        IslandRepository.updateMusic(
            MusicActivity(
                packageName = ctrl.packageName,
                appName = getAppLabel(ctrl.packageName),
                title = title,
                artist = artist,
                albumArt = art,
                isPlaying = isPlaying,
                durationMs = duration.coerceAtLeast(0L),
                positionMs = if (duration > 0L) position.coerceIn(0L, duration) else position,
                accentColor = accent,
                customActions = customActions,
                isLiked = isLiked
            )
        )

        if (isPlaying && duration > 0L) {
            startPositionTicker()
        } else {
            positionTickerJob?.cancel()
        }
    }

    private fun extractCustomActionIcon(pkg: String, iconRes: Int): Bitmap? {
        if (iconRes == 0) return null
        return try {
            val pkgCtx = createPackageContext(pkg, 0)
            val drawable = ResourcesCompat.getDrawable(pkgCtx.resources, iconRes, pkgCtx.theme)
                ?: return null
            drawableToBitmap(drawable, 64)
        } catch (_: Exception) {
            null
        }
    }

    private fun startPositionTicker() {
        if (positionTickerJob?.isActive == true) return
        positionTickerJob = scope.launch {
            while (true) {
                delay(500L)
                val ctrl = activeController ?: break
                val st = ctrl.playbackState ?: break
                if (st.state != PlaybackState.STATE_PLAYING) break
                val current = IslandRepository.uiState.value.music ?: break
                val elapsed = if (st.lastPositionUpdateTime > 0L) {
                    ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
                } else {
                    0L
                }
                val computed = (st.position + elapsed).coerceIn(0L, current.durationMs.coerceAtLeast(1L))
                IslandRepository.updateMusic(current.copy(positionMs = computed))
            }
        }
    }

    private fun scanExistingNotifications() {
        try {
            activeNotifications?.forEach { sbn ->
                handlePostedNotification(sbn)
            }
        } catch (_: Exception) {
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        handlePostedNotification(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        IslandRepository.removeNotificationByKey(sbn.key)
    }

    private fun handlePostedNotification(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg == packageName) return
        if (IslandRepository.isAppMuted(pkg)) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()

        // 1. Detect Calls (Incoming / Ongoing)
        val isCallCategory = notification.category == Notification.CATEGORY_CALL
        val isCallStyle = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            extras?.getString(Notification.EXTRA_TEMPLATE)?.contains("CallStyle") == true
        val isDialerOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0 &&
            pkg in setOf(
                "com.android.incallui",
                "com.vivo.incallui",
                "com.google.android.dialer",
                "com.android.dialer",
                "com.samsung.android.incallui"
            )

        if (isCallCategory || isCallStyle || isDialerOngoing) {
            val actions = notification.actions.orEmpty()
            val answerAction = actions.firstOrNull { act ->
                val label = act.title?.toString()?.lowercase().orEmpty()
                label.contains("answer") || label.contains("accept") || label.contains("pick")
            }
            val declineAction = actions.firstOrNull { act ->
                val label = act.title?.toString()?.lowercase().orEmpty()
                label.contains("decline") || label.contains("reject") ||
                    label.contains("hang") || label.contains("end") || label.contains("dismiss")
            }
            val muteAction = actions.firstOrNull { act ->
                val label = act.title?.toString()?.lowercase().orEmpty()
                label.contains("mute") || label.contains("mic")
            }
            val speakerAction = actions.firstOrNull { act ->
                val label = act.title?.toString()?.lowercase().orEmpty()
                label.contains("speaker") || label.contains("hands-free") ||
                    label.contains("handsfree") || label.contains("loudspeaker") ||
                    label.contains("audio") || label.contains("earpiece")
            }
            @Suppress("DEPRECATION")
            val remoteActions = if (muteAction == null || speakerAction == null) {
                extractRemoteViewCallActions(pkg, notification)
            } else {
                Pair(null, null)
            }
            val extraAnswer = if (Build.VERSION.SDK_INT >= 34) {
                extras?.getParcelable("android.answerIntent", PendingIntent::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras?.getParcelable("android.answerIntent") as? PendingIntent
            }
            val extraDecline = if (Build.VERSION.SDK_INT >= 34) {
                extras?.getParcelable("android.declineIntent", PendingIntent::class.java)
                    ?: extras?.getParcelable("android.hangUpIntent", PendingIntent::class.java)
            } else {
                @Suppress("DEPRECATION")
                (extras?.getParcelable("android.declineIntent") as? PendingIntent)
                    ?: (extras?.getParcelable("android.hangUpIntent") as? PendingIntent)
            }
            val isIncoming = answerAction != null || extraAnswer != null

            val callStartMs = if (notification.`when` > 0L) notification.`when` else System.currentTimeMillis()
            IslandRepository.updateCall(
                CallActivity(
                    key = sbn.key,
                    packageName = pkg,
                    callerName = title.ifBlank { getAppLabel(pkg) },
                    callerSubtext = text.ifBlank { if (isIncoming) "Incoming Call" else "Ongoing Call" },
                    isIncoming = isIncoming,
                    isOngoing = !isIncoming,
                    startTimeMs = callStartMs,
                    avatar = extractAppIcon(pkg),
                    answerIntent = answerAction?.actionIntent ?: extraAnswer,
                    declineIntent = declineAction?.actionIntent ?: extraDecline,
                    muteIntent = muteAction?.actionIntent,
                    speakerIntent = speakerAction?.actionIntent,
                    contentIntent = notification.contentIntent,
                    onMuteAction = remoteActions.first,
                    onSpeakerAction = remoteActions.second
                )
            )
            IslandRepository.syncCallAudioState(this)
            return
        }

        // Ignore media transport notifications since MediaSessionManager handles them cleanly
        if (notification.category == Notification.CATEGORY_TRANSPORT ||
            extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true
        ) {
            return
        }

        if (!IslandRepository.settings.value.showNotificationPill ||
            !IslandRepository.isNotifAllowed(pkg)
        ) {
            return
        }

        if (title.isBlank() && text.isBlank()) return

        val progressMax = extras?.getInt(Notification.EXTRA_PROGRESS_MAX, 0) ?: 0
        val progress = extras?.getInt(Notification.EXTRA_PROGRESS, 0) ?: 0
        val hasProgress = progressMax > 0 && (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0

        // Skip silent ongoing background service notifications unless they show active progress
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0 && !hasProgress) {
            return
        }

        IslandRepository.updateNotification(
            NotificationActivity(
                key = sbn.key,
                packageName = pkg,
                appName = getAppLabel(pkg),
                title = title.ifBlank { getAppLabel(pkg) },
                text = text,
                appIcon = extractAppIcon(pkg),
                timestamp = sbn.postTime,
                hasProgress = hasProgress,
                progress = progress,
                maxProgress = progressMax.coerceAtLeast(1),
                contentIntent = notification.contentIntent
            )
        )
    }

    private fun getAppLabel(pkg: String): String {
        return try {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            pkg.substringAfterLast('.')
        }
    }

    private fun extractAppIcon(pkg: String): Bitmap? {
        return try {
            val drawable = packageManager.getApplicationIcon(pkg)
            drawableToBitmap(drawable, 96)
        } catch (_: Exception) {
            null
        }
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return Bitmap.createScaledBitmap(drawable.bitmap, sizePx, sizePx, true)
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }

    @Suppress("DEPRECATION")
    private fun extractRemoteViewCallActions(
        pkg: String,
        notification: Notification
    ): Pair<(() -> Unit)?, (() -> Unit)?> {
        val rv = notification.bigContentView ?: notification.contentView ?: notification.headsUpContentView
            ?: return Pair(null, null)
        return try {
            val pkgRes = try {
                createPackageContext(pkg, Context.CONTEXT_IGNORE_SECURITY).resources
            } catch (_: Exception) {
                null
            }
            val container = FrameLayout(this)
            val root = rv.apply(this, container)
            var muteView: View? = null
            var speakerView: View? = null

            fun walk(v: View) {
                val desc = v.contentDescription?.toString()?.lowercase().orEmpty()
                val text = (v as? TextView)?.text?.toString()?.lowercase().orEmpty()
                val idName = if (v.id != View.NO_ID && pkgRes != null) {
                    try {
                        pkgRes.getResourceEntryName(v.id).lowercase()
                    } catch (_: Exception) {
                        ""
                    }
                } else ""
                val combined = "$desc $text $idName"

                if (muteView == null && (combined.contains("mute") || combined.contains("mic"))) {
                    if (v.isClickable || v.hasOnClickListeners()) muteView = v
                }
                if (speakerView == null && (
                        combined.contains("speaker") ||
                            combined.contains("handsfree") ||
                            combined.contains("hands-free") ||
                            combined.contains("loudspeaker") ||
                            combined.contains("earpiece") ||
                            combined.contains("audio")
                        )
                ) {
                    if (v.isClickable || v.hasOnClickListeners()) speakerView = v
                }
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount) {
                        walk(v.getChildAt(i))
                    }
                }
            }
            walk(root)

            val mainHandler = Handler(Looper.getMainLooper())
            val muteCallback: (() -> Unit)? = muteView?.let { target ->
                { mainHandler.post { try { target.performClick() } catch (_: Exception) {} } }
            }
            val speakerCallback: (() -> Unit)? = speakerView?.let { target ->
                { mainHandler.post { try { target.performClick() } catch (_: Exception) {} } }
            }
            Pair(muteCallback, speakerCallback)
        } catch (_: Throwable) {
            Pair(null, null)
        }
    }
}
