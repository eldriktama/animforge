package com.example.engine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import com.example.model.AnimationProject
import com.example.model.SceneShot
import com.example.model.StudioAspectRatio

@Composable
fun AnimationStageCanvas(
    project: AnimationProject,
    scene: SceneShot,
    sceneProgress: Float,
    totalElapsedSec: Float,
    voiceLevel: Float,
    showDirectorHud: Boolean,
    modifier: Modifier = Modifier
) {
    val ratio = StudioAspectRatio.fromId(project.aspectRatio).ratio

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(ratio.coerceIn(0.56f, 1.85f))
            .clip(RoundedCornerShape(16.dp))
            .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .background(Color(0xFF06090F))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawIntoCanvas { canvas ->
                SceneCanvasDrawer.drawFrame(
                    canvas = canvas.nativeCanvas,
                    width = size.width,
                    height = size.height,
                    project = project,
                    scene = scene,
                    sceneProgress = sceneProgress,
                    totalElapsedSec = totalElapsedSec,
                    voiceLevel = voiceLevel,
                    showDirectorHud = showDirectorHud
                )
            }
        }

        // Live Director Telemetry Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.62f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "EP ${project.episodeNumber} • SC ${scene.sceneNumber} • ${scene.shotType}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF00E5FF),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Surface(
                color = Color.Black.copy(alpha = 0.62f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "${scene.cameraMove} • ${scene.vfxType}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFFB300),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

fun parseHexColor(hex: String, fallback: Color): Color {
    return try {
        val clean = hex.removePrefix("#")
        if (clean.length == 6) Color(("FF$clean").toLong(16)) else fallback
    } catch (_: Exception) {
        fallback
    }
}
