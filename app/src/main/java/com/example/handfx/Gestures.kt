package com.example.handfx

import kotlin.math.abs
import kotlin.math.hypot

/** Titik landmark ternormalisasi (0..1), sama seperti di script Python. */
data class NormalizedPoint(val x: Float, val y: Float)

/**
 * Port langsung dari fungsi deteksi gestur di hand_effects.py.
 * Indeks landmark MediaPipe: 0 pergelangan, 4 jempol, 8 telunjuk,
 * 12 tengah, 16 manis, 20 kelingking.
 */
object Gestures {
    private val TIPS = intArrayOf(4, 8, 12, 16, 20)
    private val PIPS = intArrayOf(2, 6, 10, 14, 18)

    private fun dist(a: NormalizedPoint, b: NormalizedPoint): Float =
        hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()).toFloat()

    private fun handSize(lm: List<NormalizedPoint>): Float = dist(lm[0], lm[9]) + 1e-6f

    /** [jempol, telunjuk, tengah, manis, kelingking] */
    fun fingersUp(lm: List<NormalizedPoint>): BooleanArray {
        val up = BooleanArray(5)
        up[0] = dist(lm[4], lm[17]) > dist(lm[3], lm[17])
        for (i in 1..4) {
            up[i] = dist(lm[TIPS[i]], lm[0]) > dist(lm[PIPS[i]], lm[0])
        }
        return up
    }

    /** Jempol ke bawah, 4 jari lain menekuk, jempol tidak menempel telunjuk. */
    fun isThumbDown(lm: List<NormalizedPoint>, up: BooleanArray): Boolean {
        val size = handSize(lm)
        val othersFolded = !up[1] && !up[2] && !up[3] && !up[4]
        val pointingDown = lm[4].y > lm[3].y && lm[3].y > lm[2].y
        val belowKnuckle = lm[4].y > lm[5].y + 0.35f * size
        val vertical = abs(lm[4].y - lm[2].y) > abs(lm[4].x - lm[2].x)
        val notTouchingIndex = dist(lm[4], lm[8]) > 0.5f * size
        return othersFolded && pointingDown && belowKnuckle && vertical && notTouchingIndex
    }

    /** Jempol & telunjuk bertemu, 3 jari lain menekuk. */
    fun isFingerHeart(lm: List<NormalizedPoint>, up: BooleanArray): Boolean {
        val close = dist(lm[4], lm[8]) < 0.45f * handSize(lm)
        return close && !up[2] && !up[3] && !up[4]
    }

    /** Metal/rock: telunjuk + kelingking berdiri, tengah & manis menekuk. */
    fun isRock(lm: List<NormalizedPoint>, up: BooleanArray): Boolean =
        up[1] && up[4] && !up[2] && !up[3]

    /** Dua tangan membentuk hati; return titik tengahnya. */
    fun twoHandHeart(hands: List<List<NormalizedPoint>>): NormalizedPoint? {
        if (hands.size < 2) return null
        val a = hands[0]
        val b = hands[1]
        val ref = (handSize(a) + handSize(b)) / 2f
        return if (dist(a[4], b[4]) < 0.8f * ref && dist(a[8], b[8]) < 0.8f * ref) {
            NormalizedPoint(
                (a[4].x + b[4].x + a[8].x + b[8].x) / 4f,
                (a[4].y + b[4].y + a[8].y + b[8].y) / 4f
            )
        } else {
            null
        }
    }
}
