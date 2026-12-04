package com.example.handfx

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.util.Size
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.Segmenter
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executor

class MainActivity : AppCompatActivity() {

    private lateinit var imageView: ImageView
    private lateinit var statusText: TextView

    private val renderer = FxRenderer()
    private var landmarker: HandLandmarker? = null
    private var segmenter: Segmenter? = null

    private val thread = HandlerThread("HandFx").apply { start() }
    private val handler = Handler(thread.looper)
    private val executor = Executor { runnable -> handler.post(runnable) }

    @Volatile
    private var pendingBitmap: Bitmap? = null
    @Volatile
    private var pendingMask: Bitmap? = null
    @Volatile
    private var discoActive = false
    @Volatile
    private var frontCamera = true
    private var lastLabel = ""

    private val requestPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else statusText.text = "Izin kamera ditolak"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        imageView = findViewById(R.id.cameraView)
        statusText = findViewById(R.id.statusText)

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            requestPermission.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onDestroy() {
        segmenter?.close()
        landmarker?.close()
        thread.quitSafely()
        super.onDestroy()
    }

    // ---------------------------------------------------------- kamera ---
    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener(
            {
                try {
                    setupLandmarker()
                    setupSegmenter()

                    val provider = providerFuture.get()
                    val selector = if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                        frontCamera = true
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        frontCamera = false
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }

                    val analyzer = ImageAnalysis.Builder()
                        .setTargetResolution(Size(640, 480))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analyzer.setAnalyzer(executor) { proxy -> analyze(proxy) }

                    provider.unbindAll()
                    provider.bindToLifecycle(this, selector, analyzer)

                    statusText.text = "Jempol bawah=Hujan+Petir | Love=Hati | Metal=Disko+Laser"
                } catch (e: Exception) {
                    Log.e(TAG, "Gagal memulai kamera / MediaPipe", e)
                    statusText.text = "Error: ${e.message}"
                }
            },
            ContextCompat.getMainExecutor(this)
        )
    }

    private fun setupLandmarker() {
        fun create(delegate: Delegate): HandLandmarker {
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(
                    BaseOptions.builder()
                        .setModelAssetPath(MODEL_NAME)
                        .setDelegate(delegate)
                        .build()
                )
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(2)
                .setResultListener { result, _ -> handler.post { onResult(result) } }
                .setErrorListener { error -> Log.e(TAG, "MediaPipe: ${error.message}") }
                .build()
            return HandLandmarker.createFromOptions(this, options)
        }

        landmarker = try {
            create(Delegate.GPU)
        } catch (e: Exception) {
            Log.w(TAG, "GPU delegate gagal, coba CPU", e)
            create(Delegate.CPU)
        }
    }

    /** ML Kit selfie segmentation: model disertakan di APK, tidak butuh GPU. */
    private fun setupSegmenter() {
        try {
            val options = SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.STREAM_MODE)
                .enableRawSizeMask()
                .build()
            segmenter = Segmentation.getClient(options)
        } catch (e: Exception) {
            Log.w(TAG, "Segmenter tidak tersedia: ${e.message}")
            segmenter = null
        }
    }

    /** ImageProxy (YUV_420_888) -> Bitmap tegak -> cermin untuk kamera depan. */
    private fun analyze(proxy: ImageProxy) {
        try {
            var bmp = proxy.toBitmapCompat()
            val rotated = rotateAndMirror(bmp, proxy.imageInfo.rotationDegrees, frontCamera)
            if (rotated !== bmp) bmp.recycle()
            bmp = rotated

            pendingBitmap = bmp

            // Segmentasi hanya saat disko aktif, dan async lewat Task ML Kit.
            if (discoActive && segmenter != null) {
                try {
                    val input = InputImage.fromBitmap(bmp, 0)
                    segmenter!!.process(input)
                        .addOnSuccessListener(executor) { segMask ->
                            try {
                                val buf = segMask.buffer.duplicate().apply { rewind() }
                                val mw = segMask.width
                                val mh = segMask.height
                                val px = IntArray(mw * mh)
                                for (i in 0 until mw * mh) {
                                    val v = (buf.getFloat() * 255f).toInt().coerceIn(0, 255)
                                    px[i] = Color.rgb(v, v, v)
                                }
                                val mb = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888)
                                mb.setPixels(px, 0, mw, 0, 0, mw, mh)
                                pendingMask = mb
                            } catch (t: Throwable) {
                                pendingMask = null
                            }
                        }
                        .addOnFailureListener(executor) { pendingMask = null }
                } catch (t: Throwable) {
                    pendingMask = null
                }
            } else {
                pendingMask = null
            }

            val mpImage = BitmapImageBuilder(bmp).build()
            landmarker?.detectAsync(mpImage, SystemClock.uptimeMillis())
        } finally {
            proxy.close()
        }
    }

    // ---------------------------------------------------------- hasil ---
    private fun onResult(result: HandLandmarkerResult) {
        val hands = result.landmarks().map { hand ->
            hand.map { NormalizedPoint(it.x(), it.y()) }
        }

        val center = Gestures.twoHandHeart(hands)
        val heartPoints = mutableListOf<NormalizedPoint>()
        var rain = false
        var heart = false
        var disco = false
        var active = 0

        for (lm in hands) {
            val up = Gestures.fingersUp(lm)
            when {
                center != null -> {
                    heart = true
                    active++
                }
                Gestures.isFingerHeart(lm, up) -> {
                    heart = true
                    active++
                    heartPoints.add(
                        NormalizedPoint((lm[4].x + lm[8].x) / 2f, (lm[4].y + lm[8].y) / 2f)
                    )
                }
                Gestures.isThumbDown(lm, up) -> {
                    rain = true
                    active++
                }
                Gestures.isRock(lm, up) -> {
                    disco = true
                    active++
                }
            }
        }
        if (center != null) heartPoints.add(center)
        discoActive = disco

        val bmp = pendingBitmap ?: return
        val canvas = Canvas(bmp)
        renderer.updateAndDraw(
            canvas,
            bmp.width,
            bmp.height,
            GestureState(
                rain = rain,
                heart = heart,
                disco = disco,
                heartPoints = heartPoints,
                power = if (active >= 2) 2 else 1,
            ),
            SystemClock.uptimeMillis(),
            pendingMask,
        )
        imageView.post { imageView.setImageBitmap(bmp) }

        val label = when {
            heart && center != null -> "Love 2 tangan"
            heart -> "Love"
            rain -> "Hujan + Petir"
            disco -> "Disko + Laser"
            hands.isEmpty() -> "Tidak ada tangan"
            else -> "${hands.size} tangan terdeteksi"
        }
        if (label != lastLabel) {
            lastLabel = label
            statusText.post { statusText.text = "$label\nJempol bawah=Hujan | Love=Hati | Metal=Disko" }
        }
    }

    // ------------------------------------------------------ util gambar ---
    private fun ImageProxy.toBitmapCompat(): Bitmap {
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]

        val yBuf = yPlane.buffer.duplicate().apply { rewind() }
        val uBuf = uPlane.buffer.duplicate().apply { rewind() }
        val vBuf = vPlane.buffer.duplicate().apply { rewind() }

        val yData = ByteArray(yBuf.remaining()).also { yBuf.get(it) }
        val uData = ByteArray(uBuf.remaining()).also { uBuf.get(it) }
        val vData = ByteArray(vBuf.remaining()).also { vBuf.get(it) }

        val nv21 = ByteArray(width * height * 3 / 2)
        for (row in 0 until height) {
            System.arraycopy(yData, row * yPlane.rowStride, nv21, row * width, width)
        }

        var idx = width * height
        val uvHeight = height / 2
        val uvWidth = width / 2
        for (row in 0 until uvHeight) {
            for (col in 0 until uvWidth) {
                val uIndex = row * uPlane.rowStride + col * uPlane.pixelStride
                val vIndex = row * vPlane.rowStride + col * vPlane.pixelStride
                nv21[idx++] = vData[vIndex]
                nv21[idx++] = uData[uIndex]
            }
        }

        val yuv = YuvImage(nv21, ImageFormat.NV21, width, height, null)
        val out = ByteArrayOutputStream()
        yuv.compressToJpeg(Rect(0, 0, width, height), 100, out)
        return BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size())
    }

    private fun rotateAndMirror(src: Bitmap, rotation: Int, mirror: Boolean): Bitmap {
        var bmp = src
        if (rotation != 0) {
            val m = Matrix().apply { postRotate(rotation.toFloat()) }
            bmp = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        }
        if (mirror) {
            val m = Matrix().apply { postScale(-1f, 1f, bmp.width / 2f, bmp.height / 2f) }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        return bmp
    }

    private companion object {
        const val TAG = "HandFx"
        const val MODEL_NAME = "hand_landmarker.task"
    }
}
