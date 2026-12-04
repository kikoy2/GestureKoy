package com.example.handfx

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

data class GestureState(
    val rain: Boolean = false,
    val heart: Boolean = false,
    val disco: Boolean = false,
    val heartPoints: List<NormalizedPoint> = emptyList(),
    val power: Int = 1,
)

/** Efek Canvas: hujan+petir ramai, hati kecil, disko di belakang badan (mask ML Kit). */
class FxRenderer {
    private val random = Random()

    private data class Drop(var x: Float, var y: Float, val speed: Float, val len: Float)
    private data class Heart(
        var x: Float, var y: Float, val vx: Float, val vy: Float,
        val size: Float, var life: Float, val fill: Int, val edge: Int,
    )
    private data class Spark(
        var x: Float, var y: Float, var vx: Float, var vy: Float,
        var life: Float, val color: Int, val size: Float,
    )

    private val drops = mutableListOf<Drop>()
    private val hearts = mutableListOf<Heart>()
    private val sparks = mutableListOf<Spark>()
    private var bolts = mutableListOf<List<Pair<Float, Float>>>()

    private val palette = arrayOf(
        Color.rgb(203, 182, 255) to Color.rgb(140, 100, 230),
        Color.rgb(180, 140, 255) to Color.rgb(120, 70, 220),
        Color.rgb(255, 190, 220) to Color.rgb(230, 120, 170),
        Color.rgb(190, 230, 255) to Color.rgb(110, 170, 230),
        Color.rgb(255, 220, 180) to Color.rgb(240, 150, 90),
        Color.rgb(200, 255, 220) to Color.rgb(110, 210, 150),
    )

    private var prevMs = 0L
    private var discoI = 0f
    private var flash = 0f
    private var strobe = 0f
    private var lastBolt = 0L
    private var lastStrobe = 0L

    private val heartUnit = FloatArray(96).also { arr ->
        for (i in 0 until 48) {
            val t = 2.0 * Math.PI * i / 47.0
            arr[2 * i] = (16.0 * sin(t).pow(3) / 16.0).toFloat()
            arr[2 * i + 1] =
                (-(13.0 * cos(t) - 5.0 * cos(2 * t) - 2.0 * cos(3 * t) - cos(4 * t)) / 16.0).toFloat()
        }
    }

    fun updateAndDraw(
        canvas: Canvas, w: Int, h: Int, state: GestureState, now: Long, mask: Bitmap?,
    ) {
        val dt = if (prevMs == 0L) 0.016f else ((now - prevMs).coerceIn(1L, 100L) / 1000f)
        prevMs = now
        val s = w / 640f

        // ------------------------------------------------ hujan + petir ---
        if (state.rain) {
            repeat(7 * state.power.coerceAtLeast(1)) {
                drops.add(
                    Drop(
                        x = random.nextFloat() * w,
                        y = -random.nextFloat() * h * 0.5f,
                        speed = 620f + random.nextFloat() * 620f,
                        len = 20f + random.nextFloat() * 34f,
                    )
                )
            }
            while (drops.size > 340) drops.removeAt(0)
            if (now - lastBolt > 105L) {
                lastBolt = now
                flash = 1f
                bolts.add(makeBolt(w, h))
                if (state.power >= 2) bolts.add(makeBolt(w, h))
                while (bolts.size > 4) bolts.removeAt(0)
            }
        }
        flash = max(0f, flash - dt * 2.1f)

        val dropIt = drops.iterator()
        while (dropIt.hasNext()) {
            val d = dropIt.next()
            d.y += d.speed * dt
            d.x -= d.speed * 0.24f * dt
            if (d.y > h) dropIt.remove()
        }
        if (drops.isNotEmpty()) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(220, 215, 240, 255)
                strokeWidth = 2.4f * s
            }
            val pale = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(110, 255, 255, 255)
                strokeWidth = 1f * s
            }
            for (d in drops) {
                canvas.drawLine(d.x, d.y, d.x + d.len * 0.26f, d.y + d.len, p)
                canvas.drawLine(
                    d.x + 1.5f * s, d.y - d.len * 0.3f,
                    d.x + 1.5f * s, d.y - d.len * 0.05f, pale,
                )
            }
        }
        if (bolts.isNotEmpty()) {
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((90 * flash).toInt(), 180, 220, 255)
                strokeWidth = 12f * s
            }
            val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((255 * flash).toInt(), 255, 255, 255)
                strokeWidth = 3.5f * s
            }
            for (b in bolts) {
                for (i in 1 until b.size) {
                    canvas.drawLine(b[i - 1].first, b[i - 1].second, b[i].first, b[i].second, glow)
                    canvas.drawLine(b[i - 1].first, b[i - 1].second, b[i].first, b[i].second, core)
                }
                val idx = b.size / 2
                val bx = b[idx].first + (random.nextFloat() - 0.5f) * w * 0.28f
                val by = b[idx].second + h * 0.12f
                canvas.drawLine(b[idx].first, b[idx].second, bx, by, core)
            }
        }
        if (flash > 0f) canvas.drawARGB((70 * flash).toInt(), 225, 238, 255)

        // ------------------------------------------------------ hati ---
        if (state.heart) {
            for (pt in state.heartPoints) {
                repeat(5) {
                    val c = palette[random.nextInt(palette.size)]
                    hearts.add(
                        Heart(
                            x = pt.x * w + (random.nextFloat() - 0.5f) * 55f * s,
                            y = pt.y * h + (random.nextFloat() - 0.5f) * 55f * s,
                            vx = (random.nextFloat() - 0.5f) * 110f * s,
                            vy = -(85f + random.nextFloat() * 150f) * s,
                            size = (11f + random.nextFloat() * 16f) * s,
                            life = 1f,
                            fill = c.first,
                            edge = c.second,
                        )
                    )
                }
            }
            while (hearts.size > 150) hearts.removeAt(0)
        }
        val heartIt = hearts.iterator()
        while (heartIt.hasNext()) {
            val ht = heartIt.next()
            ht.x += ht.vx * dt
            ht.y += ht.vy * dt
            ht.life -= dt * 0.42f
            if (ht.life <= 0f) heartIt.remove()
        }
        for (ht in hearts) {
            drawHeart(canvas, ht.x, ht.y, ht.size, ht.fill, ht.edge, ht.life)
            drawHeart(
                canvas, ht.x + ht.vx * 0.05f, ht.y + ht.vy * 0.05f,
                ht.size * 0.5f, ht.fill, ht.edge, ht.life * 0.4f,
            )
        }

        // ------------- disko + laser: digambar di layer, badan dikosongkan ---
        val target = if (state.disco) 1f else 0f
        discoI += (target - discoI) * min(1f, dt * 8f)
        if (discoI > 0.01f) {
            try {
                val fxBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val fx = Canvas(fxBitmap)

                val cx = w / 2f
                val cy = h / 2f
                val hue = ((now / 14L) % 360L).toFloat()
                val c = Color.HSVToColor(floatArrayOf(hue, 0.9f, 1f))

                val washColor = Color.argb(
                    (120 * discoI).toInt(), Color.red(c), Color.green(c), Color.blue(c)
                )
                val shader = RadialGradient(
                    cx, cy, min(w, h) * 0.30f,
                    Color.TRANSPARENT, washColor, Shader.TileMode.CLAMP,
                )
                fx.drawPaint(Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })

                val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
                val len = max(w, h) * 1.6f
                val inner = min(w, h) * 0.24f
                for (k in 0 until 12) {
                    val ang = now / 1000f * 1.5f + (k * Math.PI / 6.0).toFloat()
                    val x1 = cx + cos(ang) * inner
                    val y1 = cy + sin(ang) * inner
                    val x2 = cx + cos(ang) * len
                    val y2 = cy + sin(ang) * len
                    val spread = 0.05f + 0.035f * abs(sin(ang * 4f))
                    val nx = -sin(ang) * len * spread
                    val ny = cos(ang) * len * spread
                    val path = Path().apply {
                        moveTo(x1, y1)
                        lineTo(x2 + nx, y2 + ny)
                        lineTo(x2 - nx, y2 - ny)
                        close()
                    }
                    beamPaint.color = Color.argb(
                        (120 * discoI).toInt(), Color.red(c), Color.green(c), Color.blue(c)
                    )
                    fx.drawPath(path, beamPaint)
                }

                if (state.disco) {
                    repeat(14) {
                        sparks.add(
                            Spark(
                                x = random.nextFloat() * w,
                                y = random.nextFloat() * h,
                                vx = (random.nextFloat() - 0.5f) * 240f * s,
                                vy = (random.nextFloat() - 0.5f) * 240f * s,
                                life = 1f,
                                color = Color.HSVToColor(
                                    floatArrayOf(random.nextFloat() * 360f, 0.9f, 1f)
                                ),
                                size = (2.5f + random.nextFloat() * 4f) * s,
                            )
                        )
                    }
                    while (sparks.size > 240) sparks.removeAt(0)
                    if (now - lastStrobe > 320L) {
                        lastStrobe = now
                        strobe = 1f
                    }
                }
                strobe = max(0f, strobe - dt * 3.2f)
                if (strobe > 0f) fx.drawARGB((55 * strobe * discoI).toInt(), 255, 255, 255)

                val sparkIt = sparks.iterator()
                while (sparkIt.hasNext()) {
                    val sp = sparkIt.next()
                    sp.x += sp.vx * dt
                    sp.y += sp.vy * dt
                    sp.life -= dt * 0.75f
                    if (sp.x < 0f || sp.x > w) sp.vx *= -1f
                    if (sp.y < 0f || sp.y > h) sp.vy *= -1f
                    if (sp.life <= 0f) sparkIt.remove()
                }
                val spPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                for (sp in sparks) {
                    spPaint.color = Color.argb(
                        (255 * sp.life).toInt(),
                        Color.red(sp.color), Color.green(sp.color), Color.blue(sp.color),
                    )
                    fx.drawCircle(sp.x, sp.y, sp.size, spPaint)
                }

                // Hapus efek di area orang (mask putih = orang).
                if (mask != null && !mask.isRecycled) {
                    val m = if (mask.width == w && mask.height == h) {
                        mask
                    } else {
                        Bitmap.createScaledBitmap(mask, w, h, true)
                    }
                    val fxPixels = IntArray(w * h)
                    val maskPixels = IntArray(w * h)
                    fxBitmap.getPixels(fxPixels, 0, w, 0, 0, w, h)
                    m.getPixels(maskPixels, 0, w, 0, 0, w, h)
                    for (i in fxPixels.indices) {
                        val person = (maskPixels[i] shr 16) and 0xFF
                        if (person > 127) fxPixels[i] = 0
                    }
                    fxBitmap.setPixels(fxPixels, 0, w, 0, 0, w, h)
                }
                canvas.drawBitmap(fxBitmap, 0f, 0f, null)
            } catch (t: Throwable) {
                // Jangan biarkan efek menutup aplikasi.
            }
        }
    }

    private fun makeBolt(w: Int, h: Int): List<Pair<Float, Float>> {
        val pts = mutableListOf<Pair<Float, Float>>()
        var x = w * (0.08f + 0.84f * random.nextFloat())
        pts.add(x to 0f)
        val steps = 11
        for (i in 1..steps) {
            x = (x + (random.nextFloat() - 0.5f) * w * 0.2f).coerceIn(0f, w.toFloat())
            pts.add(x to h * i / steps.toFloat())
        }
        return pts
    }

    private fun drawHeart(
        canvas: Canvas, cx: Float, cy: Float, size: Float,
        fill: Int, edge: Int, alpha: Float,
    ) {
        val path = Path()
        for (i in 0 until 48) {
            val x = cx + heartUnit[2 * i] * size
            val y = cy + heartUnit[2 * i + 1] * size
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()

        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(
                (255 * alpha).toInt(), Color.red(fill), Color.green(fill), Color.blue(fill)
            )
            style = Paint.Style.FILL
        }
        canvas.drawPath(path, p)

        p.style = Paint.Style.STROKE
        p.color = Color.argb(
            (255 * alpha).toInt(), Color.red(edge), Color.green(edge), Color.blue(edge)
        )
        p.strokeWidth = max(1f, size / 9f)
        canvas.drawPath(path, p)

        p.style = Paint.Style.FILL
        p.color = Color.argb((170 * alpha).toInt(), 255, 255, 255)
        canvas.drawOval(cx - size * 0.55f, cy - size * 0.45f, cx - size * 0.15f, cy - size * 0.15f, p)
    }
}
