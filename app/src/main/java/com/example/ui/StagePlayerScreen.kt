package com.example.ui

import android.media.MediaPlayer
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.AnimationStageCanvas
import com.example.engine.AudioAnalyzer
import com.example.engine.AudioSyncEngine
import com.example.engine.BrowserHtmlExporter
import com.example.engine.Mp4VideoRenderer
import com.example.engine.UploadedNarrationAudio
import com.example.model.AnimationProject
import com.example.model.SceneShot
import com.example.viewmodel.Mp4RenderUiState
import kotlinx.coroutines.delay

@Composable
fun StagePlayerScreen(
    project: AnimationProject?,
    uploadedAudio: UploadedNarrationAudio?,
    mp4RenderState: Mp4RenderUiState,
    onProduceMp4: () -> Unit,
    onUpdateScene: (Int, SceneShot) -> Unit,
    onExportMessage: (String) -> Unit,
    onGoToStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (project == null || project.scenes.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Belum Ada Proyek Aktif", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Buat narasi dari 1 Master Prompt di tab Studio untuk memutar animasi dan merender video MP4.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onGoToStudio) {
                        Text("Kembali ke Studio")
                    }
                }
            }
        }
        return
    }

    val context = LocalContext.current
    val fallbackAudioEngine = remember(context) { AudioSyncEngine(context) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    var isPlaying by remember(project.id, uploadedAudio?.localFile?.absolutePath) { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var showDirectorHud by remember { mutableStateOf(true) }
    var activeSceneIndex by remember(project.id) { mutableIntStateOf(0) }
    var sceneElapsedSec by remember(project.id) { mutableFloatStateOf(0f) }
    var totalElapsedSec by remember(project.id) { mutableFloatStateOf(0f) }
    var editingSceneIndex by remember { mutableStateOf<Int?>(null) }

    val safeIndex = activeSceneIndex.coerceIn(0, project.scenes.lastIndex)
    val activeScene = project.scenes[safeIndex]
    val sceneDuration = activeScene.durationSeconds.toFloat().coerceAtLeast(1.5f)
    val sceneProgress = (sceneElapsedSec / sceneDuration).coerceIn(0f, 1f)
    val totalDurationSec = project.scenes.sumOf { it.durationSeconds }.toFloat().coerceAtLeast(3f)
    val globalProgress = (totalElapsedSec / totalDurationSec).coerceIn(0f, 1f)
    val liveVoiceLevel = if (isPlaying && !isMuted && uploadedAudio != null) {
        AudioAnalyzer.sampleEnvelopeAt(uploadedAudio.amplitudeEnvelope, globalProgress)
    } else {
        0f
    }

    // Manage real uploaded audio MediaPlayer when available
    DisposableEffect(uploadedAudio?.localFile?.absolutePath) {
        val file = uploadedAudio?.localFile
        val player = if (file != null && file.exists()) {
            try {
                MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    isLooping = true
                    prepare()
                    if (isPlaying) start()
                }
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        mediaPlayer = player
        onDispose {
            try {
                player?.stop()
                player?.release()
            } catch (_: Exception) {
            }
            mediaPlayer = null
        }
    }

    DisposableEffect(fallbackAudioEngine) {
        onDispose { fallbackAudioEngine.release() }
    }

    LaunchedEffect(isMuted, mediaPlayer) {
        fallbackAudioEngine.setMuted(isMuted || mediaPlayer != null)
        val vol = if (isMuted) 0f else 1f
        try {
            mediaPlayer?.setVolume(vol, vol)
        } catch (_: Exception) {
        }
    }

    LaunchedEffect(isPlaying, mediaPlayer) {
        try {
            if (isPlaying) {
                if (mediaPlayer?.isPlaying == false) mediaPlayer?.start()
            } else {
                if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause()
            }
        } catch (_: Exception) {
        }
    }

    LaunchedEffect(project.id, safeIndex, isPlaying, mediaPlayer) {
        if (isPlaying && mediaPlayer == null) {
            fallbackAudioEngine.onSceneStarted(project.scenes[safeIndex])
        }
    }

    LaunchedEffect(project.id, isPlaying, project.fps, mediaPlayer) {
        if (!isPlaying) {
            fallbackAudioEngine.stopPlaybackLoop()
            return@LaunchedEffect
        }
        if (mediaPlayer == null) {
            fallbackAudioEngine.startPlaybackLoop(this) {
                project.scenes.getOrNull(activeSceneIndex.coerceIn(0, project.scenes.lastIndex))
            }
        }
        val frameMs = (1000L / project.fps.coerceIn(24L, 60L)).coerceAtLeast(16L)
        val dt = frameMs / 1000f
        while (true) {
            delay(frameMs)
            val player = mediaPlayer
            if (player != null && player.isPlaying) {
                val posSec = (player.currentPosition / 1000f).coerceAtLeast(0f)
                totalElapsedSec = posSec
                var accum = 0f
                var foundIdx = project.scenes.lastIndex
                var foundElapsed = 0f
                for (i in project.scenes.indices) {
                    val dur = project.scenes[i].durationSeconds.toFloat().coerceAtLeast(1.5f)
                    if (posSec <= accum + dur) {
                        foundIdx = i
                        foundElapsed = (posSec - accum).coerceAtLeast(0f)
                        break
                    }
                    accum += dur
                }
                activeSceneIndex = foundIdx
                sceneElapsedSec = foundElapsed
            } else {
                val currentIdx = activeSceneIndex.coerceIn(0, project.scenes.lastIndex)
                val currentDur = project.scenes[currentIdx].durationSeconds.toFloat().coerceAtLeast(1.5f)
                sceneElapsedSec += dt
                totalElapsedSec += dt
                if (sceneElapsedSec >= currentDur) {
                    sceneElapsedSec = 0f
                    activeSceneIndex = (currentIdx + 1) % project.scenes.size
                    if (activeSceneIndex == 0) totalElapsedSec = 0f
                }
            }
        }
    }

    fun seekToScene(index: Int) {
        val target = index.coerceIn(0, project.scenes.lastIndex)
        var offsetSec = 0f
        for (i in 0 until target) {
            offsetSec += project.scenes[i].durationSeconds.toFloat().coerceAtLeast(1.5f)
        }
        activeSceneIndex = target
        sceneElapsedSec = 0f
        totalElapsedSec = offsetSec
        try {
            mediaPlayer?.seekTo((offsetSec * 1000f).toInt())
        } catch (_: Exception) {
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "EP ${project.episodeNumber} • ${project.title}",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (uploadedAudio != null) {
                                "Audio Narasi Tersinkron (${uploadedAudio.displayName})"
                            } else {
                                "Mode Preview (Unggah audio narator di Studio untuk sync suara asli)"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (uploadedAudio != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            // Full-Motion Animated Canvas Stage
            item {
                AnimationStageCanvas(
                    project = project,
                    scene = activeScene,
                    sceneProgress = sceneProgress,
                    totalElapsedSec = totalElapsedSec,
                    voiceLevel = liveVoiceLevel,
                    showDirectorHud = showDirectorHud,
                    modifier = Modifier.testTag("animation_stage_canvas")
                )
            }

            // Playback Transport Controls
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LinearProgressIndicator(
                            progress = { globalProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Adegan ${safeIndex + 1}/${project.scenes.size}: ${activeScene.title}",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = String.format("%.1fs / %.1fs", totalElapsedSec, totalDurationSec),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                seekToScene(if (safeIndex == 0) project.scenes.lastIndex else safeIndex - 1)
                            }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Adegan Sebelumnya")
                            }
                            IconButton(onClick = {
                                seekToScene(0)
                                isPlaying = true
                            }) {
                                Icon(Icons.Default.Replay, contentDescription = "Ulangi")
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                IconButton(
                                    onClick = { isPlaying = !isPlaying },
                                    modifier = Modifier.testTag("play_pause_button")
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (isPlaying) "Jeda" else "Putar",
                                        tint = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                            IconButton(onClick = {
                                seekToScene((safeIndex + 1) % project.scenes.size)
                            }) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Adegan Berikutnya")
                            }
                            IconButton(onClick = { isMuted = !isMuted }) {
                                Icon(
                                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = "Audio",
                                    tint = if (isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = { showDirectorHud = !showDirectorHud }) {
                                Icon(
                                    imageVector = Icons.Default.GridOn,
                                    contentDescription = "Garis Kamera",
                                    tint = if (showDirectorHud) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Real MP4 Production + Browser Export Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Produksi Video Asli (.MP4) & Browser", style = MaterialTheme.typography.titleMedium)

                        when (mp4RenderState) {
                            is Mp4RenderUiState.Idle -> {
                                Text(
                                    text = "Render animasi bergerak penuh + file audio narator Anda menjadi file video .MP4 gratis langsung di perangkat.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            is Mp4RenderUiState.Rendering -> {
                                LinearProgressIndicator(
                                    progress = { mp4RenderState.progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(4.dp))
                                )
                                Text(
                                    text = "${mp4RenderState.status} (${(mp4RenderState.progress * 100).toInt()}%)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            is Mp4RenderUiState.Ready -> {
                                Text(
                                    text = "Siap! File: ${mp4RenderState.file.name}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            Mp4VideoRenderer.saveMp4ToGallery(context, mp4RenderState.file)
                                                .fold(
                                                    onSuccess = { onExportMessage(it) },
                                                    onFailure = { onExportMessage("Gagal simpan galeri: ${it.localizedMessage}") }
                                                )
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Simpan Galeri")
                                    }
                                    OutlinedButton(
                                        onClick = { Mp4VideoRenderer.shareMp4(context, mp4RenderState.file) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Bagikan MP4")
                                    }
                                }
                            }
                            is Mp4RenderUiState.Error -> {
                                Text(
                                    text = mp4RenderState.message,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    isPlaying = false
                                    onProduceMp4()
                                },
                                enabled = mp4RenderState !is Mp4RenderUiState.Rendering,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("render_mp4_button")
                            ) {
                                Icon(Icons.Default.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Render .MP4", fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = {
                                    BrowserHtmlExporter.exportAndOpenInBrowser(context, project, shareOnly = false)
                                        .fold(
                                            onSuccess = { file -> onExportMessage("Membuka ${file.name} di Browser Android...") },
                                            onFailure = { err -> onExportMessage("Gagal ekspor browser: ${err.localizedMessage}") }
                                        )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("open_in_browser_button")
                            ) {
                                Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Browser HTML5", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            // Shot Sequencer
            item {
                Text("Urutan Adegan (${project.scenes.size} Shot)", style = MaterialTheme.typography.titleMedium)
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    project.scenes.forEachIndexed { idx, shot ->
                        val active = idx == safeIndex
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (active) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = if (active) 1.5.dp else 1.dp,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { seekToScene(idx) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Shot ${shot.sceneNumber}: ${shot.title} (${String.format("%.1fs", shot.durationSeconds)})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${shot.cameraMove} • ${shot.characterAction} • ${shot.vfxType}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (shot.dialogue.isNotBlank()) {
                                        Text(
                                            text = "\"${shot.dialogue}\"",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                                IconButton(onClick = { editingSceneIndex = idx }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit Shot", tint = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingSceneIndex?.let { editIdx ->
        val shotToEdit = project.scenes.getOrNull(editIdx)
        if (shotToEdit != null) {
            ShotEditorDialog(
                shot = shotToEdit,
                onDismiss = { editingSceneIndex = null },
                onSave = { updated ->
                    onUpdateScene(editIdx, updated)
                    editingSceneIndex = null
                }
            )
        }
    }
}

@Composable
private fun ShotEditorDialog(
    shot: SceneShot,
    onDismiss: () -> Unit,
    onSave: (SceneShot) -> Unit
) {
    var dialogue by remember(shot) { mutableStateOf(shot.dialogue) }
    var cameraMove by remember(shot) { mutableStateOf(shot.cameraMove) }
    var action by remember(shot) { mutableStateOf(shot.characterAction) }
    var vfx by remember(shot) { mutableStateOf(shot.vfxType) }
    var expression by remember(shot) { mutableStateOf(shot.expression) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Shot ${shot.sceneNumber}: ${shot.title}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = dialogue,
                    onValueChange = { dialogue = it.take(220) },
                    label = { Text("Teks Narasi / Subtitle Shot") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Gerakan Kamera", style = MaterialTheme.typography.labelLarge)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("DOLLY_IN", "PAN_RIGHT", "TRACKING", "ZOOM_BURST", "TILT_UP", "STATIC_HOLD").forEach { opt ->
                        FilterChip(selected = cameraMove == opt, onClick = { cameraMove = opt }, label = { Text(opt) })
                    }
                }
                Text("Aksi Karakter", style = MaterialTheme.typography.labelLarge)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("WALK_CYCLE", "RUN_CYCLE", "JUMP_SQUASH", "HERO_POSE", "TALK_GESTURE", "VICTORY_LEAP").forEach { opt ->
                        FilterChip(selected = action == opt, onClick = { action = opt }, label = { Text(opt) })
                    }
                }
                Text("Ekspresi", style = MaterialTheme.typography.labelLarge)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("HAPPY", "DETERMINED", "SURPRISED", "ANGRY", "SAD", "FOCUSED").forEach { opt ->
                        FilterChip(selected = expression == opt, onClick = { expression = opt }, label = { Text(opt) })
                    }
                }
                Text("Efek Visual (VFX)", style = MaterialTheme.typography.labelLarge)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("PARTICLES", "SPEED_LINES", "FIRE_SPARKS", "RAIN_WEATHER", "ENERGY_GLOW", "IMPACT_FLASH").forEach { opt ->
                        FilterChip(selected = vfx == opt, onClick = { vfx = opt }, label = { Text(opt) })
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    shot.copy(
                        dialogue = dialogue.trim(),
                        cameraMove = cameraMove,
                        characterAction = action,
                        expression = expression,
                        vfxType = vfx
                    )
                )
            }) { Text("Simpan") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
