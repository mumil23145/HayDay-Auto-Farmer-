package com.hayday.autofarmer.vision

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import com.hayday.autofarmer.storage.FarmProfileStore

/**
 * User-consented, read-only screen analysis. It never dispatches taps or changes the game.
 * A fresh MediaProjection consent is required for every start, as required by Android.
 */
class ScreenAnalysisService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var worker: HandlerThread? = null
    private var handler: Handler? = null
    private var lastAnalysisAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val resultData = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode == 0 || resultData == null) {
            publish("لم تصل موافقة التقاط الشاشة. أعد المحاولة من التطبيق.")
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground()
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, resultData)
            startCapture()
        } catch (e: Exception) {
            publish("تعذر بدء التقاط الشاشة: ${e.message ?: "خطأ غير معروف"}")
            stopCapture()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val channelId = "hayday_screen_analysis"
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(channelId, "تحليل شاشة Hay Day", NotificationManager.IMPORTANCE_LOW))
        }
        val notification: Notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, channelId)
                .setContentTitle("HayDay Auto Farmer")
                .setContentText("تحليل الشاشة للقراءة فقط — افتح Hay Day")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
                .setContentTitle("HayDay Auto Farmer")
                .setContentText("تحليل الشاشة للقراءة فقط")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build()
        }
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startCapture() {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val density = metrics.densityDpi

        worker = HandlerThread("HayDayFrameAnalyzer").also { it.start() }
        handler = Handler(worker!!.looper)
        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader!!.setOnImageAvailableListener({ reader ->
            val now = System.currentTimeMillis()
            if (now - lastAnalysisAt < ANALYSIS_INTERVAL_MS) {
                reader.acquireLatestImage()?.close()
                return@setOnImageAvailableListener
            }
            lastAnalysisAt = now
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val bitmap = imageToBitmap(image)
                analyzeCurrentFarm(bitmap)
                bitmap.recycle()
            } catch (e: Exception) {
                publish("خطأ أثناء تحليل الصورة: ${e.message ?: "غير معروف"}")
            } finally {
                image.close()
            }
        }, handler)

        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                publish("توقف إذن التقاط الشاشة.")
                stopCapture(stopProjection = false)
                stopSelf()
            }
        }, handler)
        virtualDisplay = projection?.createVirtualDisplay(
            "HayDayReadOnlyCapture", width, height, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, handler
        )
        if (virtualDisplay == null) throw IllegalStateException("لم يتم إنشاء قناة التقاط الشاشة")
        publish("بدأ تحليل الشاشة. افتح Hay Day واتركها في الواجهة.")
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val paddedWidth = image.width + rowPadding / pixelStride
        val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        buffer.rewind()
        padded.copyPixelsFromBuffer(buffer)
        val cropped = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
        padded.recycle()
        return cropped
    }

    private fun analyzeCurrentFarm(bitmap: Bitmap) {
        val profiles = FarmProfileStore.load(this)
        val index = FarmProfileStore.loadCycleIndex(this).coerceIn(0, (profiles.size - 1).coerceAtLeast(0))
        val farm = profiles.getOrNull(index)
        if (farm == null) {
            publish("التقاط الشاشة يعمل، لكن لم تتم إضافة مزارع بعد.")
            return
        }
        if (farm.fieldPoints.isEmpty()) {
            publish("${farm.farmName}: لا توجد إحداثيات أراضٍ محفوظة. أضف المعايرة أولاً.")
            return
        }
        val results = FieldVisionAnalyzer().analyzeAll(bitmap, farm.fieldPoints)
        val ripe = results.count { it.state == FieldVisionAnalyzer.State.RIPE }
        val empty = results.count { it.state == FieldVisionAnalyzer.State.EMPTY }
        val growing = results.count { it.state == FieldVisionAnalyzer.State.GROWING }
        val unknown = results.count { it.state == FieldVisionAnalyzer.State.UNKNOWN }
        val message = "${farm.farmName} — تحليل فقط: ناضج $ripe | فارغ $empty | ينمو $growing | غير واضح $unknown | ${bitmap.width}×${bitmap.height}"
        publish(message)
    }

    private fun publish(message: String) {
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).putExtra(EXTRA_STATUS, message))
    }

    private fun stopCapture(stopProjection: Boolean = true) {
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { imageReader?.setOnImageAvailableListener(null, null); imageReader?.close() } catch (_: Exception) {}
        imageReader = null
        val oldProjection = projection
        projection = null
        if (stopProjection) try { oldProjection?.stop() } catch (_: Exception) {}
        try { worker?.quitSafely() } catch (_: Exception) {}
        worker = null
        handler = null
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else {
            @Suppress("DEPRECATION") stopForeground(true)
        }
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.hayday.autofarmer.action.START_CAPTURE"
        const val ACTION_STOP = "com.hayday.autofarmer.action.STOP_CAPTURE"
        const val ACTION_STATUS = "com.hayday.autofarmer.action.CAPTURE_STATUS"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_STATUS = "status"
        private const val NOTIFICATION_ID = 4201
        private const val ANALYSIS_INTERVAL_MS = 1800L
    }
}
