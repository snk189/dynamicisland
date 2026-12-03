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
import kotlin.math.sqrt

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
    private const val RESAMPLE_N = 48
    private const val GRID_SIZE = 16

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
     * Stroke-order and stroke-direction independent recognizer using a 16x16 blurred spatial grid.
     * Resamples each stroke separately (never interpolating across pen-up jumps between strokes).
     */
    fun recognize(rawStrokes: List<List<GesturePoint>>): Pair<CustomGesture, Float>? {
        val nonEmpty = rawStrokes.filter { it.isNotEmpty() }
        if (nonEmpty.sumOf { it.size } < 4 || _gestures.value.isEmpty()) return null
        val candidateGrid = rasterize(normalizeMultiStroke(nonEmpty).flatten())
        var bestGesture: CustomGesture? = null
        var bestSim = -1f

        for (g in _gestures.value) {
            val gStrokes = if (g.strokes.isNotEmpty()) g.strokes else listOf(g.points)
            if (gStrokes.sumOf { it.size } < 4) continue
            val templateGrid = rasterize(normalizeMultiStroke(gStrokes).flatten())
            val sim = cosineSimilarity(candidateGrid, templateGrid)
            if (sim > bestSim) {
                bestSim = sim
                bestGesture = g
            }
        }
        return if (bestGesture != null && bestSim >= 0.42f) {
            bestGesture to bestSim
        } else {
            null
        }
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

    private fun rasterize(normPoints: List<GesturePoint>): FloatArray {
        val grid = FloatArray(GRID_SIZE * GRID_SIZE)
        for (p in normPoints) {
            val gx = ((p.x + 0.5f) * (GRID_SIZE - 1)).toInt().coerceIn(0, GRID_SIZE - 1)
            val gy = ((p.y + 0.5f) * (GRID_SIZE - 1)).toInt().coerceIn(0, GRID_SIZE - 1)
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val nx = gx + dx
                    val ny = gy + dy
                    if (nx in 0 until GRID_SIZE && ny in 0 until GRID_SIZE) {
                        val weight = when {
                            dx == 0 && dy == 0 -> 1.0f
                            dx == 0 || dy == 0 -> 0.5f
                            else -> 0.25f
                        }
                        grid[ny * GRID_SIZE + nx] = max(grid[ny * GRID_SIZE + nx], weight)
                    }
                }
            }
        }
        return grid
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0f
        var normA = 0f
        var normB = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom <= 1e-6f) 0f else dot / denom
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
        CustomGesture(
            name = "T (Torch)",
            actionType = CustomGestureActionType.TOGGLE_TORCH,
            points = normalize(
                resample(
                    listOf(
                        GesturePoint(0f, 0f),
                        GesturePoint(1f, 0f),
                        GesturePoint(0.5f, 0f),
                        GesturePoint(0.5f, 1f)
                    ),
                    RESAMPLE_N
                )
            )
        ),
        CustomGesture(
            name = "W (WhatsApp)",
            actionType = CustomGestureActionType.OPEN_APP,
            targetPackage = "com.whatsapp",
            targetAppName = "WhatsApp",
            points = normalize(
                resample(
                    listOf(
                        GesturePoint(0f, 0f),
                        GesturePoint(0.25f, 1f),
                        GesturePoint(0.5f, 0.3f),
                        GesturePoint(0.75f, 1f),
                        GesturePoint(1f, 0f)
                    ),
                    RESAMPLE_N
                )
            )
        ),
        CustomGesture(
            name = "C (Camera)",
            actionType = CustomGestureActionType.OPEN_CAMERA,
            points = normalize(
                resample(
                    listOf(
                        GesturePoint(1f, 0.15f),
                        GesturePoint(0.5f, 0f),
                        GesturePoint(0f, 0.3f),
                        GesturePoint(0f, 0.7f),
                        GesturePoint(0.5f, 1f),
                        GesturePoint(1f, 0.85f)
                    ),
                    RESAMPLE_N
                )
            )
        ),
        CustomGesture(
            name = "5G (Toggle 4G/5G)",
            actionType = CustomGestureActionType.TOGGLE_4G_5G,
            points = normalize(
                resample(
                    listOf(
                        GesturePoint(1f, 0f),
                        GesturePoint(0f, 0f),
                        GesturePoint(0f, 0.5f),
                        GesturePoint(1f, 0.5f),
                        GesturePoint(1f, 1f),
                        GesturePoint(0f, 1f)
                    ),
                    RESAMPLE_N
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
        val scale = max(maxX - minX, maxY - minY).coerceAtLeast(1e-4f)
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        val perStrokeN = (RESAMPLE_N / strokes.size.coerceAtLeast(1)).coerceIn(8, 24)
        return strokes.map { st ->
            val resampled = if (st.size >= 2) resample(st, perStrokeN) else st
            resampled.map { GesturePoint((it.x - cx) / scale, (it.y - cy) / scale) }
        }
    }

    private fun normalize(points: List<GesturePoint>): List<GesturePoint> {
        if (points.isEmpty()) return points
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in points) {
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        val scale = max(maxX - minX, maxY - minY).coerceAtLeast(1e-4f)
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        return points.map { GesturePoint((it.x - cx) / scale, (it.y - cy) / scale) }
    }
}
