package com.example.dynamicisland.util

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.provider.MediaStore
import android.widget.Toast
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.service.DynamicAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.max

data class GesturePoint(val x: Float, val y: Float)

enum class CustomGestureActionType(val label: String) {
    TOGGLE_TORCH("Toggle Torch"),
    OPEN_APP("Open App"),
    TOGGLE_4G_5G("Toggle 4G / 5G"),
    RINGER_SILENT("Mute (Silent)"),
    RINGER_VIBRATE("Vibrate Mode"),
    RINGER_NORMAL("Ring (Unmute)"),
    PLAY_PAUSE_MUSIC("Play / Pause Music"),
    TOGGLE_DND("Toggle DND"),
    OPEN_CAMERA("Open Camera"),
    START_1M_TIMER("Start 1m Timer")
}

data class CustomGesture(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val actionType: CustomGestureActionType,
    val targetPackage: String = "",
    val targetAppName: String = "",
    val targetAutomationId: String = "",
    val targetAutomationName: String = "",
    val points: List<GesturePoint>,
    val strokes: List<List<GesturePoint>> = emptyList()
)

object GestureStore {
    private const val PREFS = "dynamic_island_gestures"
    private const val KEY_JSON = "custom_gestures_json"
    private const val POINTS_PER_GESTURE = 64

    private var prefs: SharedPreferences? = null
    private val _gestures = MutableStateFlow<List<CustomGesture>>(emptyList())
    val gestures: StateFlow<List<CustomGesture>> = _gestures.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs?.getString(KEY_JSON, null)
        if (raw == null) {
            save(defaultGestures())
        } else {
            _gestures.value = parseJson(raw)
        }
    }

    fun addGesture(gesture: CustomGesture) {
        val normalized = normalizeGesture(gesture)
        save(_gestures.value + normalized)
    }

    fun updateGesture(gesture: CustomGesture) {
        val normalized = normalizeGesture(gesture)
        save(_gestures.value.map { if (it.id == normalized.id) normalized else it })
    }

    private fun normalizeGesture(gesture: CustomGesture): CustomGesture {
        val rawStrokes = if (gesture.strokes.isNotEmpty()) {
            gesture.strokes.filter { it.isNotEmpty() }
        } else {
            listOf(gesture.points)
        }
        val normStrokes = normalizeMultiStroke(rawStrokes)
        return gesture.copy(
            points = normStrokes.flatten(),
            strokes = normStrokes
        )
    }

    fun removeGesture(id: String) {
        save(_gestures.value.filterNot { it.id == id })
    }

    fun resetDefaults() {
        save(defaultGestures())
    }

    /**
     * Stroke-order and stroke-direction independent recognizer using Bidirectional Chamfer Distance
     * over individually resampled strokes (no jump-line interpolation between strokes).
     */
    fun recognize(rawStrokes: List<List<GesturePoint>>): Pair<CustomGesture, Float>? {
        val nonEmpty = rawStrokes.filter { it.isNotEmpty() }
        if (nonEmpty.sumOf { it.size } < 4 || _gestures.value.isEmpty()) return null

        val candidatePts = normalizeMultiStroke(nonEmpty).flatten()
        if (candidatePts.size < 4) return null

        var bestGesture: CustomGesture? = null
        var bestDist = Float.MAX_VALUE

        for (g in _gestures.value) {
            val gStrokes = if (g.strokes.isNotEmpty()) g.strokes else listOf(g.points)
            if (gStrokes.sumOf { it.size } < 4) continue
            val templatePts = normalizeMultiStroke(gStrokes).flatten()
            val strokePenalty = if (nonEmpty.size != gStrokes.size) 0.035f else 0f
            val d = chamferDistance(candidatePts, templatePts) + strokePenalty
            if (d < bestDist) {
                bestDist = d
                bestGesture = g
            }
        }

        // Balanced threshold: 0.26f accommodates natural human drawing variation
        return if (bestGesture != null && bestDist <= 0.26f) {
            bestGesture to (1f - (bestDist / 0.26f)).coerceIn(0f, 1f)
        } else {
            null
        }
    }

    private fun chamferDistance(a: List<GesturePoint>, b: List<GesturePoint>): Float {
        var sumA = 0f
        for (pa in a) {
            var minD = Float.MAX_VALUE
            for (pb in b) {
                val d = hypot(pa.x - pb.x, pa.y - pb.y)
                if (d < minD) minD = d
            }
            sumA += minD
        }
        var sumB = 0f
        for (pb in b) {
            var minD = Float.MAX_VALUE
            for (pa in a) {
                val d = hypot(pb.x - pa.x, pb.y - pa.y)
                if (d < minD) minD = d
            }
            sumB += minD
        }
        return 0.5f * ((sumA / a.size) + (sumB / b.size))
    }

    fun execute(context: Context, gesture: CustomGesture) {
        when (gesture.actionType) {
            CustomGestureActionType.TOGGLE_TORCH -> IslandRepository.toggleFlashlight(context)
            CustomGestureActionType.PLAY_PAUSE_MUSIC -> IslandRepository.onMediaPlayPause?.invoke()
            CustomGestureActionType.TOGGLE_DND -> IslandRepository.toggleDnd(context)
            CustomGestureActionType.START_1M_TIMER -> IslandRepository.startQuickTimer(60, "Quick Timer")
            CustomGestureActionType.TOGGLE_4G_5G -> DynamicAccessibilityService.startNetworkToggle(context)
            CustomGestureActionType.RINGER_SILENT -> setRingerMode(context, AudioManager.RINGER_MODE_SILENT, "Phone Muted (Silent)")
            CustomGestureActionType.RINGER_VIBRATE -> setRingerMode(context, AudioManager.RINGER_MODE_VIBRATE, "Vibrate Mode On")
            CustomGestureActionType.RINGER_NORMAL -> setRingerMode(context, AudioManager.RINGER_MODE_NORMAL, "Ring Mode On")
            CustomGestureActionType.OPEN_CAMERA -> {
                try {
                    val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {
                }
            }
            CustomGestureActionType.OPEN_APP -> {
                if (gesture.targetPackage.isNotBlank()) {
                    try {
                        val launch = context.packageManager.getLaunchIntentForPackage(gesture.targetPackage)
                        if (launch != null) {
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                            context.startActivity(launch)
                        } else {
                            Toast.makeText(context, "App not found: ${gesture.targetPackage}", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(context, "Could not open app: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun setRingerMode(context: Context, mode: Int, msg: String) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.ringerMode = mode
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            IslandRepository.toggleDnd(context)
        }
    }

    private fun save(list: List<CustomGesture>) {
        _gestures.value = list
        val arr = JSONArray()
        list.forEach { g ->
            val obj = JSONObject().apply {
                put("id", g.id)
                put("name", g.name)
                put("actionType", g.actionType.name)
                put("targetPackage", g.targetPackage)
                put("targetAppName", g.targetAppName)
                put("targetAutomationId", g.targetAutomationId)
                put("targetAutomationName", g.targetAutomationName)
                val pts = JSONArray()
                g.points.forEach { p ->
                    pts.put(JSONObject().put("x", p.x.toDouble()).put("y", p.y.toDouble()))
                }
                put("points", pts)
                val strokesArr = JSONArray()
                g.strokes.forEach { st ->
                    val sArr = JSONArray()
                    st.forEach { p -> sArr.put(JSONObject().put("x", p.x.toDouble()).put("y", p.y.toDouble())) }
                    strokesArr.put(sArr)
                }
                put("strokes", strokesArr)
            }
            arr.put(obj)
        }
        prefs?.edit()?.putString(KEY_JSON, arr.toString())?.apply()
    }

    private fun parseJson(raw: String): List<CustomGesture> {
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val ptsArr = obj.getJSONArray("points")
                val pts = (0 until ptsArr.length()).map { j ->
                    val p = ptsArr.getJSONObject(j)
                    GesturePoint(p.getDouble("x").toFloat(), p.getDouble("y").toFloat())
                }
                val typeName = obj.optString("actionType", CustomGestureActionType.TOGGLE_TORCH.name)
                val type = CustomGestureActionType.entries.firstOrNull { it.name == typeName }
                    ?: CustomGestureActionType.TOGGLE_TORCH
                val strokesList = mutableListOf<List<GesturePoint>>()
                val strokesArr = obj.optJSONArray("strokes")
                if (strokesArr != null) {
                    for (sIdx in 0 until strokesArr.length()) {
                        val sArr = strokesArr.getJSONArray(sIdx)
                        val st = (0 until sArr.length()).map { k ->
                            val p = sArr.getJSONObject(k)
                            GesturePoint(p.getDouble("x").toFloat(), p.getDouble("y").toFloat())
                        }
                        if (st.isNotEmpty()) strokesList.add(st)
                    }
                }
                CustomGesture(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    name = obj.optString("name", "Gesture"),
                    actionType = type,
                    targetPackage = obj.optString("targetPackage", ""),
                    targetAppName = obj.optString("targetAppName", ""),
                    targetAutomationId = obj.optString("targetAutomationId", ""),
                    targetAutomationName = obj.optString("targetAutomationName", ""),
                    points = pts,
                    strokes = strokesList
                )
            }
        } catch (_: Exception) {
            defaultGestures()
        }
    }

    private fun defaultGestures(): List<CustomGesture> = listOf(
        normalizeGesture(
            CustomGesture(
                name = "T (Torch)",
                actionType = CustomGestureActionType.TOGGLE_TORCH,
                points = emptyList(),
                strokes = listOf(
                    listOf(GesturePoint(0f, 0f), GesturePoint(1f, 0f)),
                    listOf(GesturePoint(0.5f, 0f), GesturePoint(0.5f, 1f))
                )
            )
        ),
        normalizeGesture(
            CustomGesture(
                name = "W (WhatsApp)",
                actionType = CustomGestureActionType.OPEN_APP,
                targetPackage = "com.whatsapp",
                targetAppName = "WhatsApp",
                points = emptyList(),
                strokes = listOf(
                    listOf(
                        GesturePoint(0f, 0f),
                        GesturePoint(0.25f, 1f),
                        GesturePoint(0.5f, 0.3f),
                        GesturePoint(0.75f, 1f),
                        GesturePoint(1f, 0f)
                    )
                )
            )
        ),
        normalizeGesture(
            CustomGesture(
                name = "C (Camera)",
                actionType = CustomGestureActionType.OPEN_CAMERA,
                points = emptyList(),
                strokes = listOf(
                    listOf(
                        GesturePoint(1f, 0.15f),
                        GesturePoint(0.5f, 0f),
                        GesturePoint(0f, 0.3f),
                        GesturePoint(0f, 0.7f),
                        GesturePoint(0.5f, 1f),
                        GesturePoint(1f, 0.85f)
                    )
                )
            )
        )
    )

    private fun pathLength(points: List<GesturePoint>): Float {
        var total = 0f
        for (i in 1 until points.size) {
            total += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        }
        return total
    }

    private fun resample(points: List<GesturePoint>, n: Int): List<GesturePoint> {
        if (points.size < 2) return points
        val src = points.toMutableList()
        val interval = pathLength(src) / (n - 1)
        if (interval <= 1e-5f) return List(n) { src.first() }

        val out = mutableListOf(src.first())
        var distAcc = 0f
        var i = 1
        while (i < src.size) {
            val d = hypot(src[i].x - src[i - 1].x, src[i].y - src[i - 1].y)
            if (distAcc + d >= interval) {
                val t = (interval - distAcc) / d
                val nx = src[i - 1].x + t * (src[i].x - src[i - 1].x)
                val ny = src[i - 1].y + t * (src[i].y - src[i - 1].y)
                val np = GesturePoint(nx, ny)
                out.add(np)
                src.add(i, np)
                distAcc = 0f
            } else {
                distAcc += d
            }
            i++
        }
        while (out.size < n) out.add(src.last())
        return out.take(n)
    }

    private fun normalizeMultiStroke(strokes: List<List<GesturePoint>>): List<List<GesturePoint>> {
        val all = strokes.flatten()
        if (all.isEmpty()) return strokes
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in all) {
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        val spanX = (maxX - minX).coerceAtLeast(1e-4f)
        val spanY = (maxY - minY).coerceAtLeast(1e-4f)
        val maxSpan = max(spanX, spanY)
        val scaleX = if (spanX > 0.25f * maxSpan) (0.5f * maxSpan + 0.5f * spanX) else maxSpan
        val scaleY = if (spanY > 0.25f * maxSpan) (0.5f * maxSpan + 0.5f * spanY) else maxSpan
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f

        val totalLen = strokes.sumOf { pathLength(it).toDouble() }.toFloat().coerceAtLeast(1e-4f)
        return strokes.map { st ->
            val share = ((pathLength(st) / totalLen) * POINTS_PER_GESTURE).toInt().coerceIn(10, 40)
            val resampled = if (st.size >= 2) resample(st, share) else st
            resampled.map { GesturePoint((it.x - cx) / scaleX, (it.y - cy) / scaleY) }
        }
    }
}
