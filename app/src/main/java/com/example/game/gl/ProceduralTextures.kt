package com.example.game.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.opengl.GLES20
import android.opengl.GLUtils
import kotlin.random.Random

/**
 * Generates high-resolution (512x512) procedural PBR-ready textures at GL initialization for:
 * - Multi-lane asphalt roads with aggregate grain, tire wear ruts, storm gutters, road studs & painted arrows
 * - Crisp crosswalk intersections with stop bars & turn guides
 * - Interlocking concrete sidewalk pavers
 * - Ultra-detailed architectural glass skyscrapers, masonry/brick midtown facades, and ribbed industrial cladding
 * - Lush park grass, shimmering water, and soft volumetric smoke/glow sprites
 */
class ProceduralTextures {
    val roadStraight: Int
    val intersection: Int
    val sidewalk: Int
    val facadeGlass: Int
    val facadeBrick: Int
    val facadeIndustrial: Int
    val grass: Int
    val water: Int
    val softGlow: Int

    init {
        roadStraight = uploadBitmap(createRoadStraightBitmap(), repeat = true)
        intersection = uploadBitmap(createIntersectionBitmap(), repeat = false)
        sidewalk = uploadBitmap(createSidewalkBitmap(), repeat = true)
        facadeGlass = uploadBitmap(createGlassTowerFacadeBitmap(), repeat = true)
        facadeBrick = uploadBitmap(createBrickFacadeBitmap(), repeat = true)
        facadeIndustrial = uploadBitmap(createIndustrialFacadeBitmap(), repeat = true)
        grass = uploadBitmap(createGrassBitmap(), repeat = true)
        water = uploadBitmap(createWaterBitmap(), repeat = true)
        softGlow = uploadBitmap(createSoftGlowBitmap(), repeat = false)
    }

    private fun uploadBitmap(bmp: Bitmap, repeat: Boolean): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        val wrap = if (repeat) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        bmp.recycle()
        return id
    }

    private fun createRoadStraightBitmap(): Bitmap {
        val sz = 512
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(36, 40, 48))

        val rng = Random(11)
        val grain = Paint()
        // Fine multi-tone asphalt aggregate texture
        for (i in 0 until 14000) {
            val v = 26 + rng.nextInt(32)
            grain.color = Color.rgb(v, v + 2, v + 5)
            val x = rng.nextInt(sz).toFloat()
            val y = rng.nextInt(sz).toFloat()
            c.drawRect(x, y, x + 2.2f, y + 2.2f, grain)
        }

        // Subtle asphalt tar seams & micro-cracks
        val crackPaint = Paint().apply { color = Color.argb(65, 14, 16, 20); strokeWidth = 1.6f }
        for (i in 0 until 14) {
            val sx = rng.nextFloat() * sz
            val sy = rng.nextFloat() * sz
            c.drawLine(sx, sy, sx + rng.nextFloat() * 44f - 22f, sy + rng.nextFloat() * 80f, crackPaint)
        }

        // 6-lane darkened rubber tire wear tracks
        val trackPaint = Paint().apply { color = Color.argb(38, 10, 12, 16) }
        for (laneCenter in floatArrayOf(0.11f, 0.25f, 0.40f, 0.60f, 0.75f, 0.89f)) {
            val lx = laneCenter * sz
            c.drawRect(lx - 15f, 0f, lx - 5f, sz.toFloat(), trackPaint)
            c.drawRect(lx + 5f, 0f, lx + 15f, sz.toFloat(), trackPaint)
        }

        // Concrete storm gutter & shoulder curb strip on both edges
        val gutterPaint = Paint().apply { color = Color.rgb(64, 70, 80) }
        c.drawRect(0f, 0f, 12f, sz.toFloat(), gutterPaint)
        c.drawRect(sz - 12f, 0f, sz.toFloat(), sz.toFloat(), gutterPaint)
        // Storm drain grates along gutter
        val drainPaint = Paint().apply { color = Color.rgb(22, 26, 32) }
        for (y in 40 until sz step 170) {
            c.drawRect(2f, y.toFloat(), 10f, (y + 22).toFloat(), drainPaint)
            c.drawRect(sz - 10f, y.toFloat(), sz - 2f, (y + 22).toFloat(), drainPaint)
        }

        // Solid reflective edge lines
        val edgePaint = Paint().apply { color = Color.rgb(220, 228, 238) }
        c.drawRect(14f, 0f, 20f, sz.toFloat(), edgePaint)
        c.drawRect(sz - 20f, 0f, sz - 14f, sz.toFloat(), edgePaint)

        // Double amber/gold highway centerline + glowing reflective cat's-eye road studs!
        val yellow = Paint().apply { color = Color.rgb(250, 200, 24) }
        c.drawRect(sz * 0.5f - 10f, 0f, sz * 0.5f - 3f, sz.toFloat(), yellow)
        c.drawRect(sz * 0.5f + 3f, 0f, sz * 0.5f + 10f, sz.toFloat(), yellow)
        val studPaint = Paint().apply { color = Color.rgb(255, 236, 140) }
        for (y in 20 until sz step 64) {
            c.drawRect(sz * 0.5f - 2f, y.toFloat(), sz * 0.5f + 2f, (y + 6).toFloat(), studPaint)
        }

        // Crisp 6-lane dashed white lane dividers
        val whiteDash = Paint().apply { color = Color.rgb(232, 238, 246) }
        val cyanStud = Paint().apply { color = Color.rgb(120, 235, 255) }
        for (divFrac in floatArrayOf(0.18f, 0.33f, 0.67f, 0.82f)) {
            val dx = sz * divFrac
            for (y in 16 until sz step 96) {
                c.drawRect(dx - 2.5f, y.toFloat(), dx + 2.5f, (y + 46).toFloat(), whiteDash)
                c.drawRect(dx - 2f, (y + 68).toFloat(), dx + 2f, (y + 73).toFloat(), cyanStud)
            }
        }

        // Painted directional highway lane arrows
        val arrowPaint = Paint().apply {
            color = Color.argb(175, 224, 232, 242)
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        drawRoadArrow(c, sz * 0.25f, 260f, up = true, arrowPaint)
        drawRoadArrow(c, sz * 0.75f, 260f, up = false, arrowPaint)

        return bmp
    }

    private fun drawRoadArrow(c: Canvas, cx: Float, cy: Float, up: Boolean, paint: Paint) {
        val dir = if (up) -1f else 1f
        val path = Path().apply {
            moveTo(cx, cy + dir * 32f)
            lineTo(cx - 12f, cy + dir * 10f)
            lineTo(cx - 5f, cy + dir * 10f)
            lineTo(cx - 5f, cy - dir * 24f)
            lineTo(cx + 5f, cy - dir * 24f)
            lineTo(cx + 5f, cy + dir * 10f)
            lineTo(cx + 12f, cy + dir * 10f)
            close()
        }
        c.drawPath(path, paint)
    }

    private fun createIntersectionBitmap(): Bitmap {
        val sz = 512
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(34, 38, 46))

        val rng = Random(22)
        val grain = Paint()
        for (i in 0 until 11000) {
            val v = 25 + rng.nextInt(28)
            grain.color = Color.rgb(v, v + 2, v + 5)
            val x = rng.nextInt(sz).toFloat()
            val y = rng.nextInt(sz).toFloat()
            c.drawRect(x, y, x + 2.2f, y + 2.2f, grain)
        }

        // Subtle circular wear in center of intersection
        val centerWear = Paint().apply {
            color = Color.argb(26, 12, 15, 20)
            style = Paint.Style.STROKE
            strokeWidth = 36f
        }
        c.drawCircle(sz * 0.5f, sz * 0.5f, sz * 0.24f, centerWear)

        // Crisp high-contrast zebra crosswalks along all 4 sides
        val zebra = Paint().apply { color = Color.rgb(230, 236, 244) }
        val stopBar = Paint().apply { color = Color.rgb(245, 248, 252) }
        for (i in 0 until 10) {
            val p = 46f + i * 44f
            c.drawRect(p, 12f, p + 22f, 56f, zebra)
            c.drawRect(p, sz - 56f, p + 22f, sz - 12f, zebra)
            c.drawRect(12f, p, 56f, p + 22f, zebra)
            c.drawRect(sz - 56f, p, sz - 12f, p + 22f, zebra)
        }
        // Thick white stop bars on all 4 approaches
        c.drawRect(40f, 66f, sz * 0.48f, 74f, stopBar)
        c.drawRect(sz * 0.52f, sz - 74f, sz - 40f, sz - 66f, stopBar)
        c.drawRect(66f, sz * 0.52f, 74f, sz - 40f, stopBar)
        c.drawRect(sz - 74f, 40f, sz - 66f, sz * 0.48f, stopBar)
        return bmp
    }

    private fun createSidewalkBitmap(): Bitmap {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(98, 106, 118))

        val rng = Random(33)
        val grit = Paint()
        for (i in 0 until 4200) {
            val v = 82 + rng.nextInt(34)
            grit.color = Color.rgb(v, v + 3, v + 6)
            val x = rng.nextInt(sz).toFloat()
            val y = rng.nextInt(sz).toFloat()
            c.drawRect(x, y, x + 2f, y + 2f, grit)
        }
        // Interlocking stone paver slabs with subtle shade variation
        val tilePaint = Paint()
        for (row in 0 until 8) {
            for (col in 0 until 8) {
                val shade = 92 + ((row * 17 + col * 31) % 18)
                tilePaint.color = Color.argb(60, shade, shade + 4, shade + 8)
                c.drawRect(col * 32f + 2f, row * 32f + 2f, (col + 1) * 32f - 2f, (row + 1) * 32f - 2f, tilePaint)
            }
        }
        val seam = Paint().apply { color = Color.rgb(60, 66, 76); strokeWidth = 2f }
        for (p in 0 until sz step 32) {
            c.drawLine(p.toFloat(), 0f, p.toFloat(), sz.toFloat(), seam)
            c.drawLine(0f, p.toFloat(), sz.toFloat(), p.toFloat(), seam)
        }
        return bmp
    }

    private fun createGlassTowerFacadeBitmap(): Bitmap {
        val sz = 512
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(18, 26, 38))

        val rng = Random(44)
        val cols = 10
        val rows = 10
        val cw = sz / cols.toFloat()
        val rh = sz / rows.toFloat()

        // Brushed steel/concrete floor spandrel beams & vertical aluminum mullions
        val spandrelDark = Paint().apply { color = Color.rgb(32, 44, 62) }
        val spandrelHi = Paint().apply { color = Color.rgb(54, 72, 96) }
        val mullion = Paint().apply { color = Color.rgb(24, 34, 48) }

        for (r in 0 until rows) {
            val y = r * rh
            // Architectural floor slab spandrel with top highlight strip
            c.drawRect(0f, y, sz.toFloat(), y + rh * 0.24f, spandrelDark)
            c.drawRect(0f, y + rh * 0.21f, sz.toFloat(), y + rh * 0.25f, spandrelHi)

            val floorActive = rng.nextFloat() < 0.72f
            for (col in 0 until cols) {
                val x = col * cw
                val roll = rng.nextFloat()
                val winColor = when {
                    floorActive && roll < 0.22f -> Color.rgb(255, 224, 152) // Warm lit executive office
                    floorActive && roll < 0.40f -> Color.rgb(148, 226, 255) // Cool cyan tech office
                    floorActive && roll < 0.48f -> Color.rgb(255, 192, 118) // Golden lounge
                    floorActive && roll < 0.54f -> Color.rgb(218, 240, 255) // Bright white meeting room
                    else -> Color.rgb(36, 58, 86)                           // Dark reflective glass
                }
                val wp = Paint().apply { color = winColor }
                val wx0 = x + 3.5f
                val wy0 = y + rh * 0.26f
                val wx1 = x + cw - 3.5f
                val wy1 = y + rh - 2.5f
                c.drawRect(wx0, wy0, wx1, wy1, wp)

                // Interior office ceiling/blind silhouette detail on lit windows
                if (floorActive && roll < 0.54f) {
                    val blindPaint = Paint().apply { color = Color.argb(64, 24, 32, 46) }
                    val blindH = (wy1 - wy0) * (0.18f + rng.nextFloat() * 0.28f)
                    c.drawRect(wx0, wy0, wx1, wy0 + blindH, blindPaint)
                    // Subtle desk/silhouette line at bottom of window
                    c.drawRect(wx0 + 4f, wy1 - 6f, wx1 - 6f, wy1, blindPaint)
                } else {
                    // Crisp diagonal sky reflection streak on dark glass
                    val refl = Paint().apply { color = Color.argb(62, 148, 215, 255); strokeWidth = 2.5f }
                    c.drawLine(wx0 + 3f, wy1 - 3f, wx1 - 3f, wy0 + 3f, refl)
                }

                // Vertical structural mullion bar
                c.drawRect(x, y, x + 3f, y + rh, mullion)
            }
        }
        return bmp
    }

    private fun createBrickFacadeBitmap(): Bitmap {
        val sz = 512
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(92, 70, 60))

        val rng = Random(55)
        val brick = Paint()
        // Detailed staggered brick masonry courses
        for (y in 0 until sz step 8) {
            val offset = if ((y / 8) % 2 == 0) 0 else 8
            for (x in -8 until sz step 16) {
                val r = 78 + rng.nextInt(38)
                val g = 58 + rng.nextInt(26)
                val b = 48 + rng.nextInt(22)
                brick.color = Color.rgb(r, g, b)
                c.drawRect((x + offset + 1).toFloat(), (y + 1).toFloat(), (x + offset + 15).toFloat(), (y + 7).toFloat(), brick)
            }
        }

        val cols = 6
        val rows = 6
        val cw = sz / cols.toFloat()
        val rh = sz / rows.toFloat()
        val cornice = Paint().apply { color = Color.rgb(122, 108, 98) }
        val shadow = Paint().apply { color = Color.argb(95, 24, 18, 16) }
        val frame = Paint().apply { color = Color.rgb(42, 38, 36) }
        val sill = Paint().apply { color = Color.rgb(142, 130, 118) }

        for (r in 0 until rows) {
            val y = r * rh
            // Stone cornice ledge + drop shadow per floor
            c.drawRect(0f, y, sz.toFloat(), y + 8f, cornice)
            c.drawRect(0f, y + 8f, sz.toFloat(), y + 13f, shadow)
            for (col in 0 until cols) {
                val x = col * cw
                // Recessed architectural window frame + stone sill
                c.drawRect(x + 12f, y + 18f, x + cw - 12f, y + rh - 10f, frame)
                c.drawRect(x + 9f, y + rh - 12f, x + cw - 9f, y + rh - 6f, sill)
                val lit = rng.nextFloat() < 0.46f
                val wp = Paint().apply {
                    color = if (lit) {
                        if (rng.nextFloat() < 0.75f) Color.rgb(255, 214, 132) else Color.rgb(255, 188, 110)
                    } else {
                        Color.rgb(30, 42, 58)
                    }
                }
                c.drawRect(x + 17f, y + 23f, x + cw - 17f, y + rh - 15f, wp)
                // Cross-pane window muntins
                c.drawRect(x + cw * 0.5f - 1.5f, y + 23f, x + cw * 0.5f + 1.5f, y + rh - 15f, frame)
                c.drawRect(x + 17f, y + rh * 0.52f, x + cw - 17f, y + rh * 0.52f + 3f, frame)
            }
        }
        return bmp
    }

    private fun createIndustrialFacadeBitmap(): Bitmap {
        val sz = 512
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(58, 66, 78))

        val ribDark = Paint().apply { color = Color.rgb(42, 48, 58) }
        val ribLight = Paint().apply { color = Color.rgb(78, 88, 102) }
        for (x in 0 until sz step 16) {
            c.drawRect(x.toFloat(), 0f, (x + 5).toFloat(), sz.toFloat(), ribDark)
            c.drawRect((x + 6).toFloat(), 0f, (x + 10).toFloat(), sz.toFloat(), ribLight)
        }

        // Heavy concrete structural beams
        val beam = Paint().apply { color = Color.rgb(74, 80, 90) }
        c.drawRect(0f, 0f, sz.toFloat(), 18f, beam)
        c.drawRect(0f, sz * 0.5f - 9f, sz.toFloat(), sz * 0.5f + 9f, beam)

        // Industrial clerestory windows
        val winLit = Paint().apply { color = Color.rgb(255, 208, 130) }
        val winOff = Paint().apply { color = Color.rgb(28, 38, 52) }
        val frame = Paint().apply { color = Color.rgb(34, 38, 44) }
        for (col in 0 until 4) {
            val x = col * 128f
            c.drawRect(x + 14f, 44f, x + 114f, 118f, frame)
            c.drawRect(x + 20f, 50f, x + 108f, 112f, if (col % 2 == 0) winLit else winOff)
            c.drawRect(x + 14f, 294f, x + 114f, 368f, frame)
            c.drawRect(x + 20f, 300f, x + 108f, 362f, if (col % 2 == 1) winLit else winOff)
        }
        // High-visibility industrial amber hazard band
        val stripe = Paint().apply { color = Color.rgb(232, 146, 32) }
        c.drawRect(0f, sz - 32f, sz.toFloat(), sz - 16f, stripe)
        return bmp
    }

    private fun createGrassBitmap(): Bitmap {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(30, 92, 50))
        val rng = Random(66)
        val p = Paint()
        for (i in 0 until 5400) {
            p.color = Color.rgb(22 + rng.nextInt(28), 76 + rng.nextInt(52), 34 + rng.nextInt(26))
            val x = rng.nextInt(sz).toFloat()
            val y = rng.nextInt(sz).toFloat()
            c.drawRect(x, y, x + 3f, y + 3f, p)
        }
        return bmp
    }

    private fun createWaterBitmap(): Bitmap {
        val sz = 256
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint().apply {
            shader = LinearGradient(
                0f, 0f, sz.toFloat(), sz.toFloat(),
                Color.rgb(10, 68, 114), Color.rgb(18, 128, 182), Shader.TileMode.MIRROR
            )
        }
        c.drawRect(0f, 0f, sz.toFloat(), sz.toFloat(), p)
        val ripple = Paint().apply { color = Color.argb(72, 165, 228, 255); strokeWidth = 2.5f }
        for (y in 12 until sz step 28) {
            c.drawLine(16f, y.toFloat(), 110f, (y + 4).toFloat(), ripple)
            c.drawLine(140f, (y + 12).toFloat(), 238f, (y + 9).toFloat(), ripple)
        }
        return bmp
    }

    private fun createSoftGlowBitmap(): Bitmap {
        val sz = 128
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint().apply {
            shader = RadialGradient(
                sz * 0.5f, sz * 0.5f, sz * 0.5f,
                intArrayOf(
                    Color.argb(255, 255, 255, 255),
                    Color.argb(175, 255, 255, 255),
                    Color.argb(65, 255, 255, 255),
                    Color.argb(0, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.35f, 0.70f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        c.drawCircle(sz * 0.5f, sz * 0.5f, sz * 0.5f, p)
        return bmp
    }
}
