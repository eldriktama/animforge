package com.example.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.model.AnimationProject
import com.example.model.CharacterSpec
import com.example.model.SceneShot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object SceneCanvasDrawer {

    fun drawFrame(
        canvas: Canvas,
        width: Float,
        height: Float,
        project: AnimationProject,
        scene: SceneShot,
        sceneProgress: Float,
        totalElapsedSec: Float,
        voiceLevel: Float,
        showDirectorHud: Boolean
    ) {
        val bgTop = parseColorInt(scene.bgTopHex, Color.rgb(11, 19, 43))
        val bgBottom = parseColorInt(scene.bgBottomHex, Color.rgb(28, 37, 65))
        val lightColor = parseColorInt(scene.lightingHex, Color.rgb(0, 229, 255))
        val leadChar = project.characters.firstOrNull() ?: CharacterSpec(name = "Raka")
        val secondChar = project.characters.getOrNull(1)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1. Atmospheric Color Script Sky Gradient
        paint.shader = LinearGradient(
            0f, 0f, 0f, height,
            bgTop, bgBottom, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width, height, paint)
        paint.shader = null

        // 2. Camera framing, lens zoom, angle & screen shake
        val baseZoom = when (scene.shotType) {
            "CLOSE_UP" -> 1.42f
            "EXTREME_CLOSE_UP" -> 1.78f
            "WIDE_SHOT" -> 0.88f
            else -> 1.08f
        }
        val moveZoom = when (scene.cameraMove) {
            "DOLLY_IN" -> baseZoom + sceneProgress * 0.22f
            "ZOOM_BURST" -> baseZoom + sin(sceneProgress * PI).toFloat() * 0.28f
            else -> baseZoom
        }
        val panX = when (scene.cameraMove) {
            "PAN_RIGHT" -> (sceneProgress - 0.5f) * width * 0.14f
            "TRACKING" -> sin(sceneProgress * PI * 2f).toFloat() * width * 0.04f
            else -> 0f
        }
        val tiltY = when (scene.cameraMove) {
            "TILT_UP" -> (0.5f - sceneProgress) * height * 0.12f
            else -> 0f
        }
        val angleRot = if (scene.cameraAngle == "DUTCH_TILT") -5.5f else 0f
        val angleOffsetY = when (scene.cameraAngle) {
            "LOW_ANGLE" -> height * 0.06f
            "HIGH_ANGLE" -> -height * 0.06f
            else -> 0f
        }
        val shakeAmt = if (scene.vfxType == "IMPACT_FLASH" || scene.characterAction == "JUMP_SQUASH") {
            sin(totalElapsedSec * 52f) * 5f * (1f - sceneProgress * 0.5f)
        } else {
            0f
        }

        canvas.save()
        canvas.translate(panX + shakeAmt, tiltY + angleOffsetY)
        canvas.rotate(angleRot, width * 0.5f, height * 0.5f)
        canvas.scale(moveZoom, moveZoom, width * 0.5f, height * 0.56f)

        // 3. Multi-Layer Parallax World
        drawParallaxWorld(canvas, width, height, sceneProgress, totalElapsedSec, bgBottom, lightColor, paint)

        // 4. Spotlight / Atmospheric Rim Glow
        val minDim = min(width, height)
        val glowRadius = minDim * 0.58f
        paint.shader = RadialGradient(
            width * 0.5f, height * 0.45f, glowRadius,
            withAlpha(lightColor, 95), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(width * 0.5f, height * 0.45f, glowRadius, paint)
        paint.shader = null

        // 5. Perspective Ground Plane
        val groundY = height * 0.78f
        paint.shader = LinearGradient(
            0f, groundY, 0f, height * 1.2f,
            withAlpha(bgBottom, 235), Color.rgb(5, 7, 13), Shader.TileMode.CLAMP
        )
        canvas.drawRect(-width, groundY, width * 2f, height * 1.4f, paint)
        paint.shader = null

        paint.color = withAlpha(lightColor, 140)
        paint.strokeWidth = 2.8f
        paint.style = Paint.Style.STROKE
        canvas.drawLine(-width, groundY, width * 2f, groundY, paint)
        paint.style = Paint.Style.FILL

        // Optional supporting character in background
        if (secondChar != null && (scene.shotType == "WIDE_SHOT" || scene.shotType == "MEDIUM_SHOT")) {
            canvas.save()
            canvas.translate(-minDim * 0.30f, -minDim * 0.02f)
            canvas.scale(0.76f, 0.76f, width * 0.5f, groundY)
            drawArticulatedCharacter(
                canvas = canvas,
                width = width,
                height = height,
                character = secondChar,
                scene = scene.copy(
                    characterAction = if (scene.characterAction == "RUN_CYCLE") "WALK_CYCLE" else "HERO_POSE"
                ),
                progress = sceneProgress,
                elapsed = totalElapsedSec + 1.3f,
                voiceLevel = voiceLevel * 0.35f,
                groundY = groundY,
                lightColor = lightColor
            )
            canvas.restore()
        }

        // 6. Lead Articulated Character Rig (Full Motion + Lip Sync)
        drawArticulatedCharacter(
            canvas = canvas,
            width = width,
            height = height,
            character = leadChar,
            scene = scene,
            progress = sceneProgress,
            elapsed = totalElapsedSec,
            voiceLevel = voiceLevel,
            groundY = groundY,
            lightColor = lightColor
        )

        canvas.restore()

        // 7. VFX Overlay
        drawVfxLayer(canvas, width, height, scene.vfxType, totalElapsedSec, sceneProgress, lightColor, paint)

        // 8. Transition Curtain
        when (scene.transitionType) {
            "CROSS_DISSOLVE" -> {
                val alpha = if (sceneProgress < 0.08f) (1f - sceneProgress / 0.08f) * 0.65f
                else if (sceneProgress > 0.92f) ((sceneProgress - 0.92f) / 0.08f) * 0.65f else 0f
                if (alpha > 0.01f) {
                    paint.color = Color.argb((alpha * 255).toInt(), 0, 0, 0)
                    canvas.drawRect(0f, 0f, width, height, paint)
                }
            }
            "IRIS_WIPE" -> {
                if (sceneProgress < 0.14f) {
                    val cover = 1f - (sceneProgress / 0.14f)
                    paint.color = Color.argb((cover * 185).toInt(), 0, 0, 0)
                    canvas.drawRect(0f, 0f, width, height, paint)
                }
            }
        }

        // 9. Director Composition Guides (Preview HUD)
        if (showDirectorHud) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f
            paint.color = Color.argb(55, 255, 255, 255)
            canvas.drawLine(width / 3f, 0f, width / 3f, height, paint)
            canvas.drawLine(width * 2f / 3f, 0f, width * 2f / 3f, height, paint)
            canvas.drawLine(0f, height / 3f, width, height / 3f, paint)
            canvas.drawLine(0f, height * 2f / 3f, width, height * 2f / 3f, paint)
            paint.color = Color.argb(75, 0, 229, 255)
            canvas.drawRect(width * 0.04f, height * 0.04f, width * 0.96f, height * 0.96f, paint)
            paint.style = Paint.Style.FILL
        }

        // 10. Kinetic Subtitles + Hook / CTA Banners (Rendered into both Preview & MP4!)
        drawOverlaysAndSubtitles(
            canvas = canvas,
            width = width,
            height = height,
            project = project,
            scene = scene,
            sceneProgress = sceneProgress,
            paint = paint
        )
    }

    private fun drawParallaxWorld(
        canvas: Canvas,
        width: Float,
        height: Float,
        progress: Float,
        elapsed: Float,
        horizonColor: Int,
        lightColor: Int,
        paint: Paint
    ) {
        val groundY = height * 0.78f
        val minDim = min(width, height)

        // Celestial Moon / Portal Sun
        paint.color = withAlpha(lightColor, 48)
        canvas.drawCircle(width * 0.76f - progress * 24f, height * 0.25f, minDim * 0.16f, paint)
        paint.color = withAlpha(horizonColor, 140)
        canvas.drawCircle(width * 0.76f - progress * 24f, height * 0.25f, minDim * 0.12f, paint)

        // Far Parallax Ridges
        val farPath = Path().apply {
            moveTo(-width * 0.2f, groundY)
            val steps = 8
            for (i in 0..steps) {
                val x = -width * 0.2f + (width * 1.6f) * (i.toFloat() / steps) - (progress * 35f)
                val peak = groundY - minDim * (0.14f + (i % 3) * 0.06f)
                lineTo(x, peak)
            }
            lineTo(width * 1.4f, groundY)
            close()
        }
        paint.color = Color.argb(135, 10, 14, 24)
        canvas.drawPath(farPath, paint)

        // Midground Architectural Silhouettes with Lit Windows
        val shift = progress * 68f
        val count = 9
        val spacing = width / (count - 2)
        for (i in -1..count) {
            val x = i * spacing - (shift % spacing)
            val h = height * (0.17f + ((i * 37) % 5) * 0.055f)
            val top = groundY - h
            val bw = spacing * 0.76f
            paint.color = Color.argb(200, 8, 12, 22)
            canvas.drawRect(x, top, x + bw, groundY, paint)

            paint.color = withAlpha(lightColor, 70)
            paint.strokeWidth = 2f
            canvas.drawLine(x, top, x + bw, top, paint)

            // Animated Subtle Window Lights
            val winAlpha = (90 + ((sin(elapsed * 2f + i) + 1f) * 45f)).toInt().coerceIn(40, 180)
            paint.color = withAlpha(lightColor, winAlpha)
            for (row in 1..3) {
                val wy = top + h * (row * 0.24f)
                canvas.drawRect(x + bw * 0.22f, wy, x + bw * 0.42f, wy + 5f, paint)
                canvas.drawRect(x + bw * 0.56f, wy, x + bw * 0.76f, wy + 5f, paint)
            }
        }
    }

    private fun drawArticulatedCharacter(
        canvas: Canvas,
        width: Float,
        height: Float,
        character: CharacterSpec,
        scene: SceneShot,
        progress: Float,
        elapsed: Float,
        voiceLevel: Float,
        groundY: Float,
        lightColor: Int
    ) {
        val primary = parseColorInt(character.primaryColorHex, Color.rgb(0, 229, 255))
        val secondary = parseColorInt(character.secondaryColorHex, Color.rgb(30, 41, 59))
        val accent = parseColorInt(character.accentColorHex, Color.rgb(255, 179, 0))
        val skinBase = Color.rgb(245, 210, 182)
        val skinShadow = Color.rgb(218, 174, 144)

        val unit = min(width, height) * 0.165f
        val cycleSpeed = when (scene.characterAction) {
            "RUN_CYCLE" -> 11.5f
            "WALK_CYCLE" -> 6.8f
            "VICTORY_LEAP", "JUMP_SQUASH" -> 5.5f
            else -> 3.0f
        }
        val phase = elapsed * cycleSpeed

        val horizontalTravel = when (scene.characterAction) {
            "WALK_CYCLE" -> (progress - 0.5f) * width * 0.26f
            "RUN_CYCLE" -> (progress - 0.5f) * width * 0.42f
            else -> 0f
        }

        val jumpArc = when (scene.characterAction) {
            "JUMP_SQUASH", "VICTORY_LEAP" -> abs(sin(progress * PI * 2f)).toFloat() * unit * 0.85f
            "RUN_CYCLE" -> abs(sin(phase)).toFloat() * unit * 0.18f
            "WALK_CYCLE" -> abs(sin(phase)).toFloat() * unit * 0.08f
            else -> abs(sin(phase * 0.5f)) * unit * 0.03f
        }

        val stretchY = when (scene.characterAction) {
            "JUMP_SQUASH" -> 1f + sin(progress * PI * 4f).toFloat() * 0.13f
            "RUN_CYCLE" -> 1f + sin(phase * 2f) * 0.045f
            else -> 1f + sin(elapsed * 2.5f) * 0.015f
        }
        val squashX = 1f / stretchY

        val cx = width * 0.5f + horizontalTravel
        val feetY = groundY - jumpArc
        val leanAngle = when (scene.characterAction) {
            "RUN_CYCLE" -> 11f
            "WALK_CYCLE" -> 4f
            "HERO_POSE" -> -4f
            else -> sin(elapsed * 2f) * 1.5f + voiceLevel * 3f
        }

        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Contact Shadow
        val shadowScale = (1f - (jumpArc / (unit * 1.5f))).coerceIn(0.35f, 1f)
        p.color = Color.argb((125 * shadowScale).toInt(), 0, 0, 0)
        canvas.drawOval(
            RectF(cx - unit * 0.62f * shadowScale, groundY - 5f, cx + unit * 0.62f * shadowScale, groundY + 9f),
            p
        )

        canvas.save()
        canvas.rotate(leanAngle, cx, feetY)

        val hipY = feetY - unit * 0.98f * stretchY
        val shoulderY = hipY - unit * 0.88f * stretchY
        val headCenterY = shoulderY - unit * 0.48f * stretchY + voiceLevel * unit * 0.025f
        val headCenterX = cx

        // Flowing Multi-Wave Cape / Coat Tail (Secondary Animation)
        val wave1 = sin(elapsed * 7.8f) * unit * 0.25f
        val wave2 = cos(elapsed * 6.2f) * unit * 0.34f
        val capeDir = if (scene.characterAction == "RUN_CYCLE" || scene.characterAction == "WALK_CYCLE") -1f else -0.65f
        val capePath = Path().apply {
            moveTo(cx - unit * 0.14f, shoulderY + unit * 0.04f)
            cubicTo(
                cx + capeDir * unit * 0.65f + wave1, shoulderY + unit * 0.42f,
                cx + capeDir * unit * 1.05f + wave2, hipY + unit * 0.48f,
                cx + capeDir * unit * 1.25f + wave2, hipY + unit * 0.76f
            )
            lineTo(cx + capeDir * unit * 0.28f, hipY + unit * 0.22f)
            close()
        }
        p.color = withAlpha(accent, 230)
        canvas.drawPath(capePath, p)

        // Articulated Two-Segment Legs (Thigh -> Knee -> Shin -> Boot)
        val legAngleL = when (scene.characterAction) {
            "RUN_CYCLE" -> sin(phase) * 0.72f
            "WALK_CYCLE" -> sin(phase) * 0.42f
            "JUMP_SQUASH", "VICTORY_LEAP" -> 0.32f
            else -> -0.14f
        }
        val legAngleR = when (scene.characterAction) {
            "RUN_CYCLE" -> -sin(phase) * 0.72f
            "WALK_CYCLE" -> -sin(phase) * 0.42f
            "JUMP_SQUASH", "VICTORY_LEAP" -> -0.32f
            else -> 0.14f
        }
        drawLimb(canvas, cx - unit * 0.15f, hipY, unit * 0.50f, unit * 0.48f, legAngleL, max(0.08f, -legAngleL * 0.7f), unit * 0.20f, secondary, accent, p)
        drawLimb(canvas, cx + unit * 0.15f, hipY, unit * 0.50f, unit * 0.48f, legAngleR, max(0.08f, -legAngleR * 0.7f), unit * 0.20f, secondary, accent, p)

        // Back Arm
        val armPhase = when (scene.characterAction) {
            "RUN_CYCLE" -> -sin(phase) * 0.85f
            "WALK_CYCLE" -> -sin(phase) * 0.45f
            "VICTORY_LEAP" -> -2.2f
            "TALK_GESTURE" -> -0.45f - voiceLevel * 0.65f
            else -> -0.25f
        }
        drawLimb(canvas, cx - unit * 0.32f * squashX, shoulderY + unit * 0.10f, unit * 0.42f, unit * 0.38f, armPhase, -0.45f, unit * 0.15f, primary, skinBase, p)

        // Stylized Layered Torso / Jacket
        val torsoW = unit * 0.68f * squashX
        val torsoH = unit * 0.92f * stretchY
        p.shader = LinearGradient(
            cx - torsoW / 2f, shoulderY, cx + torsoW / 2f, hipY,
            primary, darkenColor(primary, 0.72f), Shader.TileMode.CLAMP
        )
        val torsoPath = Path().apply {
            moveTo(cx - torsoW * 0.54f, shoulderY)
            lineTo(cx + torsoW * 0.54f, shoulderY)
            lineTo(cx + torsoW * 0.42f, hipY + unit * 0.08f)
            lineTo(cx - torsoW * 0.42f, hipY + unit * 0.08f)
            close()
        }
        canvas.drawPath(torsoPath, p)
        p.shader = null

        // Jacket Collar & Chest Emblem
        p.color = secondary
        canvas.drawRoundRect(
            RectF(cx - torsoW * 0.26f, shoulderY - unit * 0.04f, cx + torsoW * 0.26f, shoulderY + unit * 0.24f),
            10f, 10f, p
        )
        p.color = accent
        canvas.drawRoundRect(
            RectF(cx - torsoW * 0.18f, shoulderY + torsoH * 0.26f, cx + torsoW * 0.18f, shoulderY + torsoH * 0.40f),
            6f, 6f, p
        )

        // Front Arm (Expressive Gesture + Lip-sync emphasis)
        val frontArmAngle = when (scene.characterAction) {
            "RUN_CYCLE" -> sin(phase) * 0.85f
            "WALK_CYCLE" -> sin(phase) * 0.45f
            "VICTORY_LEAP" -> 2.2f
            "HERO_POSE" -> 0.85f
            "TALK_GESTURE" -> 0.45f + sin(elapsed * 8f) * 0.25f + voiceLevel * 0.55f
            else -> 0.24f + voiceLevel * 0.25f
        }
        drawLimb(canvas, cx + unit * 0.32f * squashX, shoulderY + unit * 0.10f, unit * 0.42f, unit * 0.38f, frontArmAngle, -0.55f, unit * 0.15f, primary, skinBase, p)

        // Neck
        p.color = skinShadow
        canvas.drawRect(cx - unit * 0.12f, shoulderY - unit * 0.16f, cx + unit * 0.12f, shoulderY + unit * 0.05f, p)

        // Head Rim Glow + Sculpted Head Contour
        val headR = unit * 0.43f
        p.color = withAlpha(lightColor, 85)
        canvas.drawCircle(headCenterX, headCenterY, headR * 1.11f, p)

        p.shader = LinearGradient(
            headCenterX - headR, headCenterY - headR, headCenterX + headR, headCenterY + headR,
            skinBase, skinShadow, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(headCenterX, headCenterY, headR, p)
        p.shader = null

        // Expressive Eyes (Blink + Colored Iris + Specular)
        val blink = sin(elapsed * 1.8f) > 0.965f
        val eyeY = headCenterY - headR * 0.05f
        val eyeOffX = headR * 0.34f
        if (blink) {
            p.color = Color.rgb(26, 31, 44)
            p.strokeWidth = 3.2f
            canvas.drawLine(headCenterX - eyeOffX - 7f, eyeY, headCenterX - eyeOffX + 7f, eyeY, p)
            canvas.drawLine(headCenterX + eyeOffX - 7f, eyeY, headCenterX + eyeOffX + 7f, eyeY, p)
        } else {
            val eyeScale = if (scene.expression == "SURPRISED") 1.25f else 1f
            for (side in listOf(-1f, 1f)) {
                val ex = headCenterX + eyeOffX * side
                p.color = Color.WHITE
                canvas.drawOval(RectF(ex - 7f * eyeScale, eyeY - 6f * eyeScale, ex + 7f * eyeScale, eyeY + 6f * eyeScale), p)
                p.color = primary
                canvas.drawCircle(ex, eyeY, 4.4f * eyeScale, p)
                p.color = Color.rgb(18, 22, 32)
                canvas.drawCircle(ex, eyeY, 2.3f * eyeScale, p)
                p.color = Color.WHITE
                canvas.drawCircle(ex - 1.5f, eyeY - 1.5f, 1.5f, p)
            }
        }

        // Dynamic Eyebrows
        val browTilt = when (scene.expression) {
            "ANGRY", "DETERMINED" -> 5.5f
            "SAD" -> -4.5f
            else -> 0f
        }
        p.color = secondary
        p.strokeWidth = 3.2f
        p.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(headCenterX - eyeOffX - 8f, eyeY - 11f - browTilt, headCenterX - eyeOffX + 8f, eyeY - 11f + browTilt, p)
        canvas.drawLine(headCenterX + eyeOffX - 8f, eyeY - 11f + browTilt, headCenterX + eyeOffX + 8f, eyeY - 11f - browTilt, p)

        // Audio-Envelope Driven Lip Sync Mouth!
        val mouthY = headCenterY + headR * 0.44f
        val effectiveTalk = if (voiceLevel > 0.04f) {
            voiceLevel * 12f
        } else if (scene.dialogue.isNotBlank() && progress < 0.88f) {
            abs(sin(elapsed * 15f)) * 7f + 1.5f
        } else {
            0f
        }

        if (effectiveTalk > 1.2f) {
            val mouthH = effectiveTalk.coerceIn(2.5f, 14f)
            val mouthW = (7f + effectiveTalk * 0.35f).coerceIn(7f, 13f)
            p.color = Color.rgb(148, 27, 45)
            canvas.drawOval(RectF(headCenterX - mouthW, mouthY - mouthH * 0.45f, headCenterX + mouthW, mouthY + mouthH * 0.55f), p)
            p.color = Color.WHITE
            canvas.drawRect(headCenterX - mouthW * 0.6f, mouthY - mouthH * 0.32f, headCenterX + mouthW * 0.6f, mouthY - mouthH * 0.10f, p)
        } else if (scene.expression == "HAPPY") {
            p.style = Paint.Style.STROKE
            p.color = Color.rgb(26, 31, 44)
            p.strokeWidth = 2.8f
            canvas.drawArc(RectF(headCenterX - 8f, mouthY - 5f, headCenterX + 8f, mouthY + 6f), 15f, 150f, false, p)
            p.style = Paint.Style.FILL
        } else {
            p.color = Color.rgb(26, 31, 44)
            p.strokeWidth = 2.6f
            canvas.drawLine(headCenterX - 6f, mouthY, headCenterX + 6f, mouthY, p)
        }

        // Stylized Layered Hair + Secondary Bang Sway
        val hairPath = Path().apply {
            moveTo(headCenterX - headR * 1.08f, headCenterY - headR * 0.06f)
            cubicTo(
                headCenterX - headR * 0.9f, headCenterY - headR * 1.48f,
                headCenterX + headR * 0.9f, headCenterY - headR * 1.48f,
                headCenterX + headR * 1.12f, headCenterY - headR * 0.06f
            )
            lineTo(headCenterX + headR * 0.65f + wave1 * 0.16f, headCenterY - headR * 0.25f)
            lineTo(headCenterX + headR * 0.15f + wave1 * 0.12f, headCenterY - headR * 0.48f)
            lineTo(headCenterX - headR * 0.25f + wave1 * 0.12f, headCenterY - headR * 0.22f)
            lineTo(headCenterX - headR * 0.72f, headCenterY - headR * 0.42f)
            close()
        }
        p.color = secondary
        canvas.drawPath(hairPath, p)

        canvas.restore()
    }

    private fun drawLimb(
        canvas: Canvas,
        startX: Float,
        startY: Float,
        len1: Float,
        len2: Float,
        angle1Rad: Float,
        bendRad: Float,
        thickness: Float,
        limbColor: Int,
        tipColor: Int,
        paint: Paint
    ) {
        val midX = startX + sin(angle1Rad) * len1
        val midY = startY + cos(angle1Rad) * len1
        val angle2Rad = angle1Rad + bendRad
        val endX = midX + sin(angle2Rad) * len2
        val endY = midY + cos(angle2Rad) * len2

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = thickness
        paint.color = limbColor
        canvas.drawLine(startX, startY, midX, midY, paint)
        canvas.drawLine(midX, midY, endX, endY, paint)

        paint.style = Paint.Style.FILL
        paint.color = tipColor
        canvas.drawCircle(endX, endY, thickness * 0.56f, paint)
    }

    private fun drawVfxLayer(
        canvas: Canvas,
        width: Float,
        height: Float,
        vfxType: String,
        elapsed: Float,
        progress: Float,
        lightColor: Int,
        paint: Paint
    ) {
        when (vfxType) {
            "SPEED_LINES" -> {
                paint.strokeWidth = 2.6f
                paint.color = withAlpha(lightColor, 95)
                for (i in 0 until 14) {
                    val y = (i * 73f + elapsed * 240f) % height
                    val x = (i * 131f + elapsed * 880f) % width
                    canvas.drawLine(x, y, x + 95f, y, paint)
                }
            }
            "RAIN_WEATHER" -> {
                paint.strokeWidth = 2f
                paint.color = Color.argb(115, 128, 222, 234)
                for (i in 0 until 30) {
                    val x = (i * 47f + elapsed * 140f) % width
                    val y = (i * 89f + elapsed * 680f) % height
                    canvas.drawLine(x, y, x - 11f, y + 26f, paint)
                }
            }
            "FIRE_SPARKS" -> {
                for (i in 0 until 18) {
                    val x = (i * 61f + sin(elapsed * 3f + i) * 28f) % width
                    val y = height - ((i * 43f + elapsed * 180f) % height)
                    paint.color = if (i % 2 == 0) Color.argb(185, 255, 179, 0) else Color.argb(185, 255, 77, 109)
                    canvas.drawCircle(x, y, 3.5f + (i % 3), paint)
                }
            }
            "IMPACT_FLASH" -> {
                val flashAlpha = ((1f - abs(progress - 0.5f) * 2f).coerceIn(0f, 1f) * 68).toInt()
                paint.color = Color.argb(flashAlpha, 255, 255, 255)
                canvas.drawCircle(width * 0.5f, height * 0.5f, max(width, height) * 0.65f, paint)
                paint.strokeWidth = 3f
                paint.color = withAlpha(lightColor, 120)
                val minDim = min(width, height)
                for (i in 0 until 10) {
                    val a = (i * 36f) * (PI / 180f)
                    canvas.drawLine(
                        width * 0.5f + cos(a).toFloat() * minDim * 0.18f,
                        height * 0.5f + sin(a).toFloat() * minDim * 0.18f,
                        width * 0.5f + cos(a).toFloat() * minDim * 0.48f,
                        height * 0.5f + sin(a).toFloat() * minDim * 0.48f,
                        paint
                    )
                }
            }
            else -> {
                paint.color = withAlpha(lightColor, 115)
                for (i in 0 until 16) {
                    val x = (i * 79f + cos(elapsed * 1.5f + i) * 30f) % width
                    val y = (i * 53f + sin(elapsed * 2f + i) * 25f) % height
                    canvas.drawCircle(x, y, 3f + (i % 4), paint)
                }
            }
        }
    }

    private fun drawOverlaysAndSubtitles(
        canvas: Canvas,
        width: Float,
        height: Float,
        project: AnimationProject,
        scene: SceneShot,
        sceneProgress: Float,
        paint: Paint
    ) {
        val textSize = (min(width, height) * 0.040f).coerceIn(13f, 34f)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = textSize
        paint.typeface = when (scene.subtitleStyle) {
            "CINEMATIC_SERIF" -> Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            "NEON_GLITCH" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            else -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val isFirst = scene.sceneNumber <= 1L
        val isLast = scene.sceneNumber >= project.scenes.size.toLong()

        if (isFirst && project.hookLine.isNotBlank() && sceneProgress < 0.55f) {
            drawBadgeText(canvas, width, height * 0.14f, "HOOK: ${project.hookLine}", Color.rgb(255, 77, 109), Color.WHITE, paint)
        } else if (isLast && project.ctaText.isNotBlank() && sceneProgress > 0.45f) {
            drawBadgeText(canvas, width, height * 0.14f, project.ctaText, Color.rgb(0, 229, 255), Color.rgb(11, 14, 20), paint)
        }

        if (scene.dialogue.isNotBlank()) {
            val subTextColor = when (scene.subtitleStyle) {
                "NEON_GLITCH" -> Color.rgb(0, 229, 255)
                "COMIC_POP" -> Color.rgb(255, 213, 79)
                else -> Color.WHITE
            }
            drawWrappedSubtitle(canvas, width, height, scene.dialogue, subTextColor, paint)
        }
    }

    private fun drawBadgeText(
        canvas: Canvas,
        width: Float,
        centerY: Float,
        text: String,
        bgColor: Int,
        fgColor: Int,
        paint: Paint
    ) {
        val clipped = text.take(58)
        val tw = paint.measureText(clipped) + 32f
        val bh = paint.textSize * 1.7f
        paint.color = withAlpha(bgColor, 215)
        canvas.drawRoundRect(
            RectF(width * 0.5f - tw / 2f, centerY - bh / 2f, width * 0.5f + tw / 2f, centerY + bh / 2f),
            12f, 12f, paint
        )
        paint.color = fgColor
        canvas.drawText(clipped, width * 0.5f, centerY + paint.textSize * 0.34f, paint)
    }

    private fun drawWrappedSubtitle(
        canvas: Canvas,
        width: Float,
        height: Float,
        text: String,
        textColor: Int,
        paint: Paint
    ) {
        val maxLineWidth = width * 0.84f
        val words = text.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxLineWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        val finalLines = lines.take(2)
        if (finalLines.isEmpty()) return

        val lineHeight = paint.textSize * 1.32f
        val boxHeight = finalLines.size * lineHeight + 18f
        val maxMeasured = finalLines.maxOf { paint.measureText(it) } + 34f
        val bottomY = height * 0.94f
        val topY = bottomY - boxHeight

        paint.color = Color.argb(188, 6, 9, 15)
        canvas.drawRoundRect(
            RectF(width * 0.5f - maxMeasured / 2f, topY, width * 0.5f + maxMeasured / 2f, bottomY),
            14f, 14f, paint
        )

        paint.color = textColor
        finalLines.forEachIndexed { idx, line ->
            val ly = topY + 12f + paint.textSize + idx * lineHeight
            canvas.drawText(line, width * 0.5f, ly, paint)
        }
    }

    private fun parseColorInt(hex: String, fallback: Int): Int {
        return try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            fallback
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun darkenColor(color: Int, factor: Float): Int {
        return Color.rgb(
            (Color.red(color) * factor).toInt().coerceIn(0, 255),
            (Color.green(color) * factor).toInt().coerceIn(0, 255),
            (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        )
    }
}
