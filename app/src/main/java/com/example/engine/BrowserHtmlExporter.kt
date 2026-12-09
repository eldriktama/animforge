package com.example.engine

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.model.AnimationProject
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object BrowserHtmlExporter {

    fun exportAndOpenInBrowser(
        context: Context,
        project: AnimationProject,
        shareOnly: Boolean = false
    ): Result<File> {
        return try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeSlug = project.title
                .lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifBlank { "animforge_project" }
                .take(40)
            val htmlFile = File(exportDir, "${safeSlug}_animforge.html")
            htmlFile.writeText(buildStandaloneHtml(project), Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                htmlFile
            )

            if (shareOnly) {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/html"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "${project.title} — AnimForge Studio")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(
                    Intent.createChooser(shareIntent, "Bagikan Animasi HTML5 Browser")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } else {
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "text/html")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(viewIntent)
                } catch (_: Exception) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/html"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(
                        Intent.createChooser(shareIntent, "Buka / Bagikan ke Browser Android")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            Result.success(htmlFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildStandaloneHtml(project: AnimationProject): String {
        val projectJson = JSONObject().apply {
            put("title", project.title)
            put("episodeNumber", project.episodeNumber)
            put("genre", project.genre)
            put("fps", project.fps)
            put("aspectRatio", project.aspectRatio)
            put("narrationScript", project.narrationScript)
            put("hookLine", project.hookLine)
            put("ctaText", project.ctaText)
            put("characters", JSONArray().apply {
                project.characters.forEach { c ->
                    put(JSONObject().apply {
                        put("name", c.name)
                        put("primary", c.primaryColorHex)
                        put("secondary", c.secondaryColorHex)
                        put("accent", c.accentColorHex)
                    })
                }
            })
            put("scenes", JSONArray().apply {
                project.scenes.forEach { s ->
                    put(JSONObject().apply {
                        put("sceneNumber", s.sceneNumber)
                        put("title", s.title)
                        put("duration", s.durationSeconds)
                        put("shotType", s.shotType)
                        put("cameraMove", s.cameraMove)
                        put("action", s.characterAction)
                        put("expression", s.expression)
                        put("dialogue", s.dialogue)
                        put("bgTop", s.bgTopHex)
                        put("bgBottom", s.bgBottomHex)
                        put("light", s.lightingHex)
                        put("vfx", s.vfxType)
                    })
                }
            })
        }.toString()

        return """
<!DOCTYPE html>
<html lang="id">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>${escapeHtml(project.title)} — AnimForge Browser Studio</title>
<style>
  body { margin:0; background:#090C12; color:#F3F6FC; font-family:system-ui,-apple-system,sans-serif; display:flex; flex-direction:column; align-items:center; min-height:100vh; padding:14px; box-sizing:border-box; }
  .card { width:100%; max-width:920px; background:#111622; border:1px solid #263147; border-radius:18px; padding:16px; box-shadow:0 20px 44px rgba(0,0,0,0.5); }
  h1 { margin:0 0 4px; font-size:20px; color:#00E5FF; }
  .meta { font-size:12px; color:#9AA5BA; margin-bottom:12px; }
  canvas { width:100%; border-radius:14px; background:#05070D; border:1px solid #232C3F; display:block; }
  .controls { display:flex; gap:10px; flex-wrap:wrap; margin-top:12px; align-items:center; }
  button, label.filebtn { background:#00E5FF; color:#090C12; border:none; border-radius:10px; padding:10px 14px; font-weight:700; cursor:pointer; font-size:13px; display:inline-block; }
  button.sec, label.filebtn.sec { background:#1A2130; color:#F3F6FC; border:1px solid #2B354B; }
  input[type=file] { display:none; }
  .sub { margin-top:10px; padding:10px 14px; background:#090C12; border-radius:10px; font-size:14px; text-align:center; min-height:22px; border:1px solid #1F2738; }
</style>
</head>
<body>
<div class="card">
  <h1>Ep.${project.episodeNumber} • ${escapeHtml(project.title)}</h1>
  <div class="meta">${escapeHtml(project.genre)} • ${project.fps} FPS • ${escapeHtml(project.aspectRatio)} • Full-Motion Rig &amp; Browser Audio Sync</div>
  <canvas id="stage" width="960" height="540"></canvas>
  <div class="sub" id="subtitle">Unggah file narasi atau tekan Putar untuk sinkronisasi karakter penuh</div>
  <div class="controls">
    <button id="playBtn">Putar / Jeda</button>
    <button class="sec" id="restartBtn">Ulangi</button>
    <label class="filebtn sec">Unggah Audio Narasi<input type="file" id="audioInput" accept="audio/*"></label>
    <button class="sec" id="recordBtn">Rekam WebM</button>
    <span id="hud" style="font-family:monospace;font-size:12px;color:#FFB300;">SC 1</span>
  </div>
  <audio id="audioEl" style="display:none"></audio>
</div>
<script>
const DATA = $projectJson;
const canvas = document.getElementById('stage');
const ctx = canvas.getContext('2d');
if (DATA.aspectRatio === '9:16') { canvas.width = 540; canvas.height = 960; }
else if (DATA.aspectRatio === '1:1') { canvas.width = 720; canvas.height = 720; }

const audioEl = document.getElementById('audioEl');
let playing = false, sceneIdx = 0, sceneElapsed = 0, totalElapsed = 0, lastTs = performance.now();
let audioCtx = null, analyser = null, freqData = null, hasUploadedAudio = false;
let mediaRecorder = null, recordedChunks = [];

document.getElementById('audioInput').onchange = (e) => {
  const file = e.target.files[0];
  if (!file) return;
  audioEl.src = URL.createObjectURL(file);
  audioEl.onloadedmetadata = () => {
    hasUploadedAudio = true;
    const totalDur = DATA.scenes.reduce((a, s) => a + (s.duration || 4), 0) || 1;
    const ratio = audioEl.duration / totalDur;
    DATA.scenes.forEach(s => { s.duration = Math.max(1.5, (s.duration || 4) * ratio); });
    setupAudioAnalyser();
    restartAll();
  };
};

function setupAudioAnalyser() {
  try {
    if (!audioCtx) audioCtx = new (window.AudioContext || window.webkitAudioContext)();
    if (!analyser) {
      const src = audioCtx.createMediaElementSource(audioEl);
      analyser = audioCtx.createAnalyser();
      analyser.fftSize = 128;
      src.connect(analyser);
      analyser.connect(audioCtx.destination);
      freqData = new Uint8Array(analyser.frequencyBinCount);
    }
  } catch (e) {}
}

function getVoiceLevel() {
  if (hasUploadedAudio && analyser && !audioEl.paused) {
    analyser.getByteFrequencyData(freqData);
    let sum = 0;
    for (let i = 0; i < freqData.length; i++) sum += freqData[i];
    return Math.min(1, (sum / freqData.length) / 110);
  }
  return playing ? (0.35 + 0.55 * Math.abs(Math.sin(totalElapsed * 11))) : 0;
}

function restartAll() {
  sceneIdx = 0; sceneElapsed = 0; totalElapsed = 0; playing = true;
  if (audioCtx && audioCtx.state === 'suspended') audioCtx.resume();
  if (hasUploadedAudio) { audioEl.currentTime = 0; audioEl.play(); }
}

document.getElementById('playBtn').onclick = () => {
  if (audioCtx && audioCtx.state === 'suspended') audioCtx.resume();
  playing = !playing;
  if (playing) {
    lastTs = performance.now();
    if (hasUploadedAudio) audioEl.play();
  } else {
    if (hasUploadedAudio) audioEl.pause();
  }
};
document.getElementById('restartBtn').onclick = restartAll;

document.getElementById('recordBtn').onclick = () => {
  if (mediaRecorder && mediaRecorder.state === 'recording') {
    mediaRecorder.stop();
    document.getElementById('recordBtn').textContent = 'Rekam WebM';
    return;
  }
  const stream = canvas.captureStream(30);
  recordedChunks = [];
  mediaRecorder = new MediaRecorder(stream, { mimeType: 'video/webm' });
  mediaRecorder.ondataavailable = (ev) => { if (ev.data.size > 0) recordedChunks.push(ev.data); };
  mediaRecorder.onstop = () => {
    const blob = new Blob(recordedChunks, { type: 'video/webm' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = (DATA.title || 'animforge').replace(/\s+/g, '_') + '.webm';
    a.click();
  };
  mediaRecorder.start();
  restartAll();
  document.getElementById('recordBtn').textContent = 'Stop & Unduh WebM';
};

function drawLimb(x1, y1, x2, y2, x3, y3, w, col) {
  ctx.strokeStyle = col; ctx.lineWidth = w; ctx.lineCap = 'round'; ctx.lineJoin = 'round';
  ctx.beginPath(); ctx.moveTo(x1, y1); ctx.lineTo(x2, y2); ctx.lineTo(x3, y3); ctx.stroke();
}

function render(now) {
  const dt = Math.min(0.05, (now - lastTs) / 1000);
  lastTs = now;
  const s = DATA.scenes[sceneIdx] || DATA.scenes[0] || { duration: 4, action: 'TALK_GESTURE', bgTop: '#0B132B', bgBottom: '#1C2541', light: '#00E5FF', dialogue: '' };
  if (playing) {
    sceneElapsed += dt; totalElapsed += dt;
    if (sceneElapsed >= (s.duration || 4)) {
      sceneElapsed = 0;
      sceneIdx = (sceneIdx + 1) % Math.max(1, DATA.scenes.length);
    }
  }
  const p = Math.min(1, sceneElapsed / (s.duration || 4));
  const w = canvas.width, h = canvas.height;
  const voice = getVoiceLevel();

  const grad = ctx.createLinearGradient(0, 0, 0, h);
  grad.addColorStop(0, s.bgTop || '#0B132B');
  grad.addColorStop(1, s.bgBottom || '#1C2541');
  ctx.fillStyle = grad;
  ctx.fillRect(0, 0, w, h);

  // Parallax city silhouettes
  for (let i = 0; i < 8; i++) {
    const bx = ((i * w * 0.16) - (totalElapsed * 25) % (w * 1.2) + w * 1.2) % (w * 1.2) - w * 0.1;
    const bh = h * (0.14 + (i % 3) * 0.08);
    ctx.fillStyle = 'rgba(0,0,0,0.28)';
    ctx.fillRect(bx, h * 0.78 - bh, w * 0.12, bh);
  }

  const ch = DATA.characters[0] || { primary:'#00E5FF', secondary:'#1E293B', accent:'#FFB300' };
  const unit = Math.min(w, h) * 0.15;
  let cx = w * 0.5;
  if (s.action === 'WALK_CYCLE') cx = w * (0.28 + p * 0.44);
  else if (s.action === 'RUN_CYCLE') cx = w * (0.2 + p * 0.6);
  const gy = h * 0.78;
  const phase = totalElapsed * (s.action === 'RUN_CYCLE' ? 11 : 5.5);
  const jump = (s.action === 'JUMP_SQUASH' || s.action === 'VICTORY_LEAP') ? Math.abs(Math.sin(p * Math.PI * 2)) * unit * 0.75 : Math.abs(Math.sin(phase)) * unit * 0.06;

  ctx.fillStyle = '#05070D';
  ctx.fillRect(0, gy, w, h - gy);
  ctx.strokeStyle = s.light || '#00E5FF';
  ctx.lineWidth = 3;
  ctx.beginPath(); ctx.moveTo(0, gy); ctx.lineTo(w, gy); ctx.stroke();

  const hipY = gy - jump - unit * 0.92;
  const shY = hipY - unit * 0.85;
  const stride = (s.action === 'WALK_CYCLE' || s.action === 'RUN_CYCLE') ? Math.sin(phase) * unit * 0.48 : Math.sin(phase * 0.4) * unit * 0.1;

  // Cape secondary motion
  ctx.fillStyle = ch.accent;
  ctx.beginPath();
  ctx.moveTo(cx - unit * 0.25, shY);
  ctx.quadraticCurveTo(cx - unit * 0.9 - Math.sin(phase) * unit * 0.2, hipY, cx - unit * 0.5, gy - jump - unit * 0.1);
  ctx.lineTo(cx + unit * 0.15, hipY);
  ctx.closePath();
  ctx.fill();

  // Legs with knees
  drawLimb(cx - unit*0.14, hipY, cx - unit*0.14 - stride*0.45, (hipY + gy - jump)*0.5, cx - unit*0.14 - stride, gy - jump, unit*0.18, ch.secondary);
  drawLimb(cx + unit*0.14, hipY, cx + unit*0.14 + stride*0.45, (hipY + gy - jump)*0.5, cx + unit*0.14 + stride, gy - jump, unit*0.18, ch.secondary);

  // Torso
  ctx.fillStyle = ch.primary;
  ctx.beginPath();
  ctx.roundRect(cx - unit * 0.3, shY, unit * 0.6, unit * 0.92, unit * 0.16);
  ctx.fill();

  // Expressive arms
  const armWave = Math.sin(phase * 1.2) * unit * 0.3 + voice * unit * 0.28;
  drawLimb(cx - unit*0.3, shY + unit*0.12, cx - unit*0.62, shY + unit*0.35 - armWave*0.4, cx - unit*0.46, shY + unit*0.65 - armWave, unit*0.15, ch.primary);
  drawLimb(cx + unit*0.3, shY + unit*0.12, cx + unit*0.62, shY + unit*0.35 + armWave*0.4, cx + unit*0.72, shY + unit*0.2 - armWave, unit*0.15, ch.primary);

  // Head + blink + audio lip-sync
  const headY = shY - unit * 0.44 + Math.sin(phase * 0.8) * unit * 0.03;
  ctx.fillStyle = '#F6D5B8';
  ctx.beginPath(); ctx.arc(cx, headY, unit * 0.38, 0, Math.PI * 2); ctx.fill();
  const blink = (Math.floor(totalElapsed * 2) % 7 === 0) ? 1 : 0.18;
  ctx.fillStyle = '#0F172A';
  ctx.beginPath(); ctx.ellipse(cx - unit*0.13, headY - unit*0.04, unit*0.05, unit*0.07*(1-blink*0.85), 0, 0, Math.PI*2); ctx.fill();
  ctx.beginPath(); ctx.ellipse(cx + unit*0.13, headY - unit*0.04, unit*0.05, unit*0.07*(1-blink*0.85), 0, 0, Math.PI*2); ctx.fill();

  ctx.fillStyle = '#881337';
  ctx.beginPath();
  ctx.ellipse(cx, headY + unit*0.16, unit*0.12, unit*(0.025 + voice*0.11), 0, 0, Math.PI*2);
  ctx.fill();

  for (let i = 0; i < 16; i++) {
    ctx.fillStyle = (s.light || '#00E5FF') + '66';
    ctx.beginPath();
    ctx.arc((i * 83 + totalElapsed * 90) % w, (i * 59 + Math.sin(totalElapsed + i) * 20) % h, 3, 0, Math.PI * 2);
    ctx.fill();
  }

  document.getElementById('hud').textContent = 'SC ' + (s.sceneNumber || (sceneIdx+1)) + ' • ' + (s.shotType || 'MEDIUM') + ' • ' + (s.action || 'ACTING');
  document.getElementById('subtitle').textContent = s.dialogue || s.title;
  requestAnimationFrame(render);
}
requestAnimationFrame(render);
</script>
</body>
</html>
        """.trimIndent()
    }

    private fun escapeHtml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
}
