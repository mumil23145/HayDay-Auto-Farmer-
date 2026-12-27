package com.hayday.autofarmer.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.hayday.autofarmer.storage.Point
import kotlin.math.max
import kotlin.math.min

/**
 * Conservative first-pass classifier for calibrated Hay Day field centers.
 * It deliberately returns UNKNOWN when the sampled patch is ambiguous.
 * This class does not tap or change the game; it only describes pixels.
 */
class FieldVisionAnalyzer(
    private val radiusPx: Int = 7,
    private val stridePx: Int = 2,
    private val ripeRatioThreshold: Float = 0.38f,
    private val emptyRatioThreshold: Float = 0.42f
) {
    init {
        require(radiusPx >= 2) { "radiusPx must be at least 2" }
        require(stridePx >= 1) { "stridePx must be positive" }
        require(ripeRatioThreshold in 0.1f..0.9f)
        require(emptyRatioThreshold in 0.1f..0.9f)
    }

    enum class State { RIPE, EMPTY, GROWING, UNKNOWN }

    data class FieldResult(
        val point: Point,
        val state: State,
        val confidence: Float,
        val ripePixelRatio: Float,
        val darkSoilPixelRatio: Float,
        val sampledPixels: Int
    )

    fun analyze(bitmap: Bitmap, point: Point): FieldResult {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return unknown(point)
        }
        if (point.x !in 0 until bitmap.width || point.y !in 0 until bitmap.height) {
            return unknown(point)
        }

        var total = 0
        var ripe = 0
        var darkSoil = 0
        var green = 0
        val hsv = FloatArray(3)
        val left = max(0, point.x - radiusPx)
        val right = min(bitmap.width - 1, point.x + radiusPx)
        val top = max(0, point.y - radiusPx)
        val bottom = min(bitmap.height - 1, point.y + radiusPx)

        var y = top
        while (y <= bottom) {
            var x = left
            while (x <= right) {
                val dx = x - point.x
                val dy = y - point.y
                if (dx * dx + dy * dy <= radiusPx * radiusPx) {
                    Color.colorToHSV(bitmap.getPixel(x, y), hsv)
                    val hue = hsv[0]
                    val sat = hsv[1]
                    val value = hsv[2]
                    total++
                    // Golden/yellow wheat: hue band plus sufficient saturation and brightness.
                    if (hue in 32f..62f && sat >= 0.34f && value >= 0.48f) ripe++
                    // Dark, low-value brown soil. Ambiguous dark areas are not acted upon.
                    if (hue in 8f..38f && sat >= 0.16f && value <= 0.48f) darkSoil++
                    // Green vegetation is a useful clue that the crop is still growing.
                    if (hue in 65f..165f && sat >= 0.22f && value >= 0.22f) green++
                }
                x += stridePx
            }
            y += stridePx
        }

        if (total < 8) return unknown(point)
        val ripeRatio = ripe.toFloat() / total
        val soilRatio = darkSoil.toFloat() / total
        val greenRatio = green.toFloat() / total

        val state: State
        val confidence: Float
        when {
            ripeRatio >= ripeRatioThreshold -> {
                state = State.RIPE
                confidence = (ripeRatio / 0.78f).coerceIn(0f, 1f)
            }
            soilRatio >= emptyRatioThreshold && ripeRatio < 0.12f -> {
                state = State.EMPTY
                confidence = (soilRatio / 0.82f).coerceIn(0f, 1f)
            }
            greenRatio >= 0.18f || (ripeRatio in 0.08f..0.30f) -> {
                state = State.GROWING
                confidence = max(greenRatio, ripeRatio).coerceIn(0f, 1f)
            }
            else -> {
                state = State.UNKNOWN
                confidence = 0f
            }
        }

        return FieldResult(point, state, confidence, ripeRatio, soilRatio, total)
    }

    fun analyzeAll(bitmap: Bitmap, points: List<Point>): List<FieldResult> =
        points.map { analyze(bitmap, it) }

    private fun unknown(point: Point) = FieldResult(point, State.UNKNOWN, 0f, 0f, 0f, 0)
}
