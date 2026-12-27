package com.hayday.autofarmer.vision

import com.hayday.autofarmer.storage.Point

/** Scales stored calibration points when the captured frame size differs from calibration size. */
object CalibrationMapper {
    fun scale(point: Point, calibratedWidth: Int, calibratedHeight: Int, frameWidth: Int, frameHeight: Int): Point? {
        if (calibratedWidth <= 0 || calibratedHeight <= 0 || frameWidth <= 0 || frameHeight <= 0) return null
        val x = (point.x.toFloat() * frameWidth / calibratedWidth).toInt().coerceIn(0, frameWidth - 1)
        val y = (point.y.toFloat() * frameHeight / calibratedHeight).toInt().coerceIn(0, frameHeight - 1)
        return Point(x, y)
    }
}
