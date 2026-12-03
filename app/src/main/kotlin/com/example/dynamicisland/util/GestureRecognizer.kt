package com.example.dynamicisland.util

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.provider.MediaStore
import com.example.dynamicisland.data.IslandRepository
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
    val points: List<GesturePoint>
)

object GestureStore {
    private const val PREFS = "dynamic_island_gestures"
    private const val KEY_JSON = "custom_gestures_json"
    private const val RESAMPLE_N = 32

    private var prefs: SharedPreferences? = null
    private val _gestures = MutableStateFlow<List<CustomGesture>>(emptyList())
    val gestures: StateFlow<List<CustomGesture>> = _gestures.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs?.getString(KEY_JSON, null)
        if (raw == null) {
            val defaults = defaultGestures()
            save(defaults)
        } else {
            _gestures.value = parseJson(raw)
        }
    }

    fun addGesture(gesture: CustomGesture) {
        val normalized = gesture.copy(points = normalize(resample(gesture.points, RESAMPLE_N)))
        save(_gestures.value + normalized)
    }

    fun updateGesture(gesture: CustomGesture) {
        val normalized = gesture.copy(points = normalize(resample(gesture.points, RESAMPLE_N)))
        save(_gestures.value.map { if (it.id == normalized.id) normalized else it })
    }

    fun removeGesture(id: String) {
        save(_gestures.value.filterNot { it.id == id })
    }

    fun resetDefaults() {
        save(defaultGestures())
    }

    fun recognize(rawPoints: List<GesturePoint>): Pair<CustomGesture, Float>? {
        if (rawPoints.size < 4 || _gestures.value.isEmpty()) return null
        val candidate = normalize(resample(rawPoints, RESAMPLE_N))
        var bestGesture: CustomGesture? = null
        var bestDist = Float.MAX_VALUE

        for (g in _gestures.value) {
            if (g.points.size < 4) continue
            val template = normalize(resample(g.points, RESAMPLE_N))
            val d = pathDistance(candidate, template)
            if (d < bestDist) {
                bestDist = d
                bestGesture = g
            }
        }
        // Threshold ~0.58 allows natural hand-drawn variation while rejecting random scribbles
        return if (bestGesture != null && bestDist < 0.62f) {
            bestGesture to (1f - (bestDist / 0.62f)).coerceIn(0f, 1f)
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
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(launch)
                        }
                    } catch (_: Exception) {
                    }
                }
            }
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
                val pts = JSONArray()
                g.points.forEach { p ->
                    pts.put(JSONObject().put("x", p.x.toDouble()).put("y", p.y.toDouble()))
                }
                put("points", pts)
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
                CustomGesture(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    name = obj.optString("name", "Gesture"),
                    actionType = type,
                    targetPackage = obj.optString("targetPackage", ""),
                    targetAppName = obj.optString("targetAppName", ""),
                    points = pts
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
            name = "M (Music)",
            actionType = CustomGestureActionType.PLAY_PAUSE_MUSIC,
            points = normalize(
                resample(
                    listOf(
                        GesturePoint(0f, 1f),
                        GesturePoint(0.25f, 0f),
                        GesturePoint(0.5f, 0.65f),
                        GesturePoint(0.75f, 0f),
                        GesturePoint(1f, 1f)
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

    private fun pathDistance(a: List<GesturePoint>, b: List<GesturePoint>): Float {
        val count = minOf(a.size, b.size)
        if (count == 0) return Float.MAX_VALUE
        var sum = 0f
        for (i in 0 until count) {
            sum += hypot(a[i].x - b[i].x, a[i].y - b[i].y)
        }
        return sum / count
    }
}
