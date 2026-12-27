package com.hayday.autofarmer.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.os.Build
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class FarmAccessibilityService : AccessibilityService() {
    @Volatile private var foregroundPackage: String? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        foregroundPackage = event?.packageName?.toString()
    }
    override fun onInterrupt() = Unit

    /** Refuse to dispatch game taps unless Hay Day is the observed foreground app. */
    fun tap(x: Int, y: Int, durationMs: Long = 65L): Boolean {
        if (foregroundPackage != HAYDAY_PACKAGE) return false
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        val latch = CountDownLatch(1)
        var completed = false
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { completed = true; latch.countDown() }
            override fun onCancelled(gestureDescription: GestureDescription?) { latch.countDown() }
        }, null)
        if (!accepted) return false
        latch.await(2, TimeUnit.SECONDS)
        return completed
    }

    companion object {
        const val HAYDAY_PACKAGE = "com.supercell.hayday"
        @Volatile var instance: FarmAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
}
