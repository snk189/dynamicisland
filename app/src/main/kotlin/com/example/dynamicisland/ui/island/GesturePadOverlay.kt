package com.example.dynamicisland.ui.island

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.util.GesturePoint
import com.example.dynamicisland.util.GestureStore
import kotlinx.coroutines.delay

@Composable
fun GesturePadOverlay() {
    val context = LocalContext.current
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var isDrawing by remember { mutableStateOf(false) }
    var strokeEpoch by remember { mutableIntStateOf(0) }

    // Recognize 550ms after finger lift (supports 1-stroke and 2-stroke gestures)
    LaunchedEffect(strokeEpoch, isDrawing) {
        if (!isDrawing && strokeEpoch > 0 && strokes.isNotEmpty()) {
            delay(550L)
            val allStrokes = strokes.map { st -> st.map { GesturePoint(it.x, it.y) } }
            val match = GestureStore.recognize(allStrokes)
            if (match != null) {
                GestureStore.execute(context, match.first)
                IslandRepository.setGesturePadOpen(false)
            } else {
                strokes.clear()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.36f))
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        if (strokes.isEmpty()) {
                            IslandRepository.setGesturePadOpen(false)
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        isDrawing = true
                        currentStroke = listOf(offset)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        currentStroke = currentStroke + change.position
                    },
                    onDragEnd = {
                        if (currentStroke.isNotEmpty()) {
                            strokes.add(currentStroke)
                        }
                        currentStroke = emptyList()
                        isDrawing = false
                        strokeEpoch++
                    },
                    onDragCancel = {
                        currentStroke = emptyList()
                        isDrawing = false
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeStyle = Stroke(
                width = 14f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
            (strokes + listOf(currentStroke)).forEach { pts ->
                if (pts.size >= 2) {
                    val path = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 1 until pts.size) {
                            lineTo(pts[i].x, pts[i].y)
                        }
                    }
                    drawPath(
                        path = path,
                        color = Color(0xFF0A84FF).copy(alpha = 0.38f),
                        style = Stroke(width = 28f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        color = Color(0xFF64D2FF),
                        style = strokeStyle
                    )
                }
            }
        }

        IconButton(
            onClick = { IslandRepository.setGesturePadOpen(false) },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 44.dp, end = 20.dp)
                .size(36.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f))
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Close",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
