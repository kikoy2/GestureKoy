package com.example.handfx

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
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

/**
 * Efek visual versi Android Canvas (pengganti cv2.circle / fillPoly di Python).
 * Semua koordinat gambar sudah dalam piksel bitmap yang ditampilkan ImageView.
 */
class FxRenderer {
    private val random = Random()

    private data class Drop(var x: Float, var y: Float, val speed: Float, val len: Float)
    private data class Heart(
        var x: Float, var y: Float, val vx: Float, val vy: Float,
        val size: Float, var life: Float, val fill: Int, val edge: Int,
    )
    private data class Spark(
        var x: Float, var y: Float, var vx: Float, var vy: Float,
        var life: Float, val color: Int,
    )

    private val drops = mutableListOf<Drop>()
    private val hearts = mutableListOf<Heart>()
    private val sparks = mutableListOf<Spark>()

    private val palette = arrayOf(
        Color.rgb(203, 182, 255) to Color.rgb(140, 100, 230),
        Color.rgb(180, 140, 255) to Color.rgb(120, 70, 220),
        Color.rgb(255, 190, 220) to Color.rgb(230, 120, 170),
        Color.rgb(190, 230, 255) to Color.rgb(110, 170, 230),
    )

    private var prevMs = 0L
    private var tick = 0
    private var discoI = 0f
    private var flash = 0f
    private var lastBolt = 0L
    private var bolt = emptyList<Pair<Float, Float>>()

    /** Kurva hati parametrametrik yang sama seperti di script Python. */
    private val heartUnit = FloatArray(96).also { arr ->
        for (i in 0 until 48) {
            val t = 2.0 * Math.PI * i / 47.0
            arr[2 * i] = (16.0 * sin(t).pow(3) / 16.0).toFloat()
            arr[2 * i + 1] =
                (-(13.0 * cos(t) - 5.0 * cos(2 * t) - 2.0 * cos(3 * t) - cos(4 * t)) / 16.0).toFloat()
        }
    }

    fun updateAndDraw(canvas: Canvas, w: Int, h: Int, state: GestureState, now: Long) {
        val dt = if (prevMs == 0L) 0.016f else ((now - prevMs).coerceIn(1L, 100L) / 1000f)
        prevMs = now
        tick++
        val s = w / 640f

        // ------------------------------------------------ hujan + petir ---
        if (state.rain) {
            repeat(2 * state.power.coerceAtLeast(1)) {
                drops.add(
                    Drop(
                        x = random.nextFloat() * w,
                        y = -random.nextFloat() * h * 0.4f,
                        speed = 500f + random.nextFloat() * 450f,
                        len = 14f + random.nextFloat() * 24f,
                    )
                )
            }
            while (drops.size > 160) drops.removeAt(0)

            if (now - lastBolt > 200L) {
                lastBolt = now
                flash = 1f
                bolt = (0..7).map { i ->
                    w * (0.1f + 0.8f * random.nextFloat()) to h * i / 8f
                }
            }
        }

        flash = max(0f, flash - dt * 2.8f)
        val dropIt = drops.iterator()
        while (dropIt.hasNext()) {
            val d = dropIt.next()
            d.y += d.speed * dt
            d.x -= d.speed * 0.22f * dt
            if (d.y > h) dropIt.remove()
        }
        if (drops.isNotEmpty()) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(190, 210, 235, 255)
                strokeWidth = 2f * s
            }
            for (d in drops) {
                canvas.drawLine(d.x, d.y, d.x + d.len * 0.25f, d.y + d.len, p)
            }
        }
        if (flash > 0f) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((220 * flash).toInt(), 255, 255, 255)
                strokeWidth = 4f * s
            }
            for (i in 1 until bolt.size) {
                canvas.drawLine(bolt[i - 1].first, bolt[i - 1].second, bolt[i].first, bolt[i].second, p)
            }
            canvas.drawARGB((55 * flash).toInt(), 220, 235, 255)
        }

        // ------------------------------------------------------ hati ---
        if (state.heart && tick % 2 == 0 && hearts.size < 70) {
            for (pt in state.heartPoints) {
                repeat(2) {
                    val c = palette[random.nextInt(palette.size)]
                    hearts.add(
                        Heart(
                            x = pt.x * w + (random.nextFloat() - 0.5f) * 30f * s,
                            y = pt.y * h + (random.nextFloat() - 0.5f) * 30f * s,
                            vx = (random.nextFloat() - 0.5f) * 70f * s,
                            vy = -(70f + random.nextFloat() * 110f) * s,
                            size = (14f + random.nextFloat() * 20f) * s,
                            life = 1f,
                            fill = c.first,
                            edge = c.second,
                        )
                    )
                }
            }
        }
        val heartIt = hearts.iterator()
        while (heartIt.hasNext()) {
            val ht = heartIt.next()
            ht.x += ht.vx * dt
            ht.y += ht.vy * dt
            ht.life -= dt * 0.55f
            if (ht.life <= 0f) heartIt.remove()
        }
        for (ht in hearts) {
            drawHeart(canvas, ht.x, ht.y, ht.size, ht.fill, ht.edge, ht.life)
        }

        // --------------------------------------------- disko + laser ---
        val target = if (state.disco) 1f else 0f
        discoI += (target - discoI) * min(1f, dt * 5f)
        if (discoI > 0.01f) {
            val hue = ((now / 20L) % 360L).toFloat()
            val c = Color.HSVToColor(floatArrayOf(hue, 0.85f, 1f))
            canvas.drawColor(
                Color.argb((70 * discoI).toInt(), Color.red(c), Color.green(c), Color.blue(c))
            )

            val cx = w / 2f
            val cy = h / 2f
            val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            for (k in 0 until 6) {
                val ang = now / 1000f * 0.9f + (k * Math.PI / 3.0).toFloat()
                val len = max(w, h) * 1.2f
                val spread = 0.035f + 0.02f * abs(sin(ang * 3f))
                val x2 = cx + cos(ang) * len
                val y2 = cy + sin(ang) * len
                val nx = -sin(ang) * len * spread
                val ny = cos(ang) * len * spread
                val path = Path().apply {
                    moveTo(cx, cy)
                    lineTo(x2 + nx, y2 + ny)
                    lineTo(x2 - nx, y2 - ny)
                    close()
                }
                beamPaint.color =
                    Color.argb((90 * discoI).toInt(), Color.red(c), Color.green(c), Color.blue(c))
                canvas.drawPath(path, beamPaint)
            }

            if (state.disco && random.nextFloat() < 0.5f) {
                repeat(4) {
                    sparks.add(
                        Spark(
                            x = random.nextFloat() * w,
                            y = random.nextFloat() * h,
                            vx = (random.nextFloat() - 0.5f) * 160f * s,
                            vy = (random.nextFloat() - 0.5f) * 160f * s,
                            life = 1f,
                            color = Color.HSVToColor(floatArrayOf(random.nextFloat() * 360f, 0.9f, 1f)),
                        )
                    )
                }
                while (sparks.size > 90) sparks.removeAt(0)
            }
            val sparkIt = sparks.iterator()
            while (sparkIt.hasNext()) {
                val sp = sparkIt.next()
                sp.x += sp.vx * dt
                sp.y += sp.vy * dt
                sp.life -= dt * 0.9f
                if (sp.x < 0f || sp.x > w) sp.vx *= -1f
                if (sp.y < 0f || sp.y > h) sp.vy *= -1f
                if (sp.life <= 0f) sparkIt.remove()
            }
            val spPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (sp in sparks) {
                spPaint.color = Color.argb(
                    (255 * sp.life).toInt(), Color.red(sp.color), Color.green(sp.color), Color.blue(sp.color)
                )
                canvas.drawCircle(sp.x, sp.y, 3f * s, spPaint)
            }
        }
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
        p.color = Color.argb((150 * alpha).toInt(), 255, 255, 255)
        canvas.drawOval(cx - size * 0.55f, cy - size * 0.45f, cx - size * 0.15f, cy - size * 0.15f, p)
    }
}
