package com.azam.camera

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.os.Bundle
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExposureState
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Executor
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var captureButton: Button
    private lateinit var modeButton: Button
    private lateinit var lensButton: Button
    private lateinit var statusText: TextView
    private lateinit var zoomText: TextView
    private lateinit var zoomSlider: SeekBar
    private lateinit var exposureSlider: SeekBar
    private lateinit var exposureText: TextView
    private lateinit var enhancementSwitch: Switch
    private lateinit var aiInfoText: TextView

    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var camera: Camera? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var isVideoMode = false
    private var useFrontCamera = false
    private var selectedZoom = 1.0f
    private var suppressZoomCallback = false
    private var smartNaturalProcessing = true
    private var zoomAnimator: ValueAnimator? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.CAMERA] == true) startCamera()
        else toast("Izin kamera diperlukan untuk menggunakan AZAM CAMERA")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildInterface()
        requestCameraPermission()
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF050505.toInt())
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(18, 10, 18, 8)
        }
        val brand = TextView(this).apply {
            text = "AZAM CAMERA"
            textSize = 17f
            letterSpacing = 0.16f
            setTextColor(0xFFFFFFFF.toInt())
        }
        statusText = TextView(this).apply {
            text = "NATURAL · AUTO"
            textSize = 10f
            setTextColor(0xFFBDBDBD.toInt())
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        header.addView(brand, LinearLayout.LayoutParams(0, 42, 1f))
        header.addView(statusText, LinearLayout.LayoutParams(WRAP, 42))

        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(16, 8, 16, 14)
        }

        val zoomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        listOf(0.6f, 1.0f, 2.0f).forEach { ratio ->
            val button = smallButton(if (ratio == 0.6f) "0.6x" else "${ratio.toInt()}x")
            button.setOnClickListener { animateZoomTo(ratio) }
            zoomRow.addView(button, LinearLayout.LayoutParams(0, 42, 1f).apply {
                marginStart = 5; marginEnd = 5
            })
        }
        lensButton = smallButton("FLIP")
        lensButton.setOnClickListener {
            if (recording != null) {
                toast("Hentikan video sebelum mengganti kamera depan/belakang")
            } else {
                useFrontCamera = !useFrontCamera
                selectedZoom = 1f
                startCamera()
            }
        }
        zoomRow.addView(lensButton, LinearLayout.LayoutParams(0, 42, 1f).apply {
            marginStart = 5; marginEnd = 5
        })

        zoomText = TextView(this).apply {
            text = "ZOOM 1.0x"
            textSize = 11f
            setTextColor(0xFFE5E5E5.toInt())
            gravity = Gravity.CENTER
        }
        zoomSlider = SeekBar(this).apply {
            max = 100
            progress = 10
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser || suppressZoomCallback) return
                    val min = camera?.cameraInfo?.zoomState?.value?.minZoomRatio ?: 1f
                    val max = camera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f
                    val ratio = min + (max - min) * progress / 100f
                    applyZoom(ratio, updateSlider = false)
                }
            })
        }

        exposureText = TextView(this).apply {
            text = "EXPOSURE  ±0"
            textSize = 10f
            setTextColor(0xFFBDBDBD.toInt())
            gravity = Gravity.CENTER
        }
        exposureSlider = SeekBar(this).apply {
            max = 100
            progress = 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val exposure = camera?.cameraInfo?.exposureState ?: return
                    val range = exposure.exposureCompensationRange
                    val index = range.lower + ((range.upper - range.lower) * progress / 100f).roundToInt()
                    camera?.cameraControl?.setExposureCompensationIndex(index)
                    exposureText.text = "EXPOSURE  $index"
                }
            })
        }

        modeButton = smallButton("PHOTO  |  VIDEO")
        modeButton.setOnClickListener {
            if (recording != null) return@setOnClickListener
            isVideoMode = !isVideoMode
            modeButton.text = if (isVideoMode) "VIDEO  |  PHOTO" else "PHOTO  |  VIDEO"
            captureButton.text = if (isVideoMode) "●  START VIDEO" else "TAKE PHOTO"
            statusText.text = if (isVideoMode) "VIDEO · FHD · STABILIZATION REQUESTED" else "NATURAL · PHOTO"
        }

        captureButton = Button(this).apply {
            text = "TAKE PHOTO"
            isAllCaps = false
            textSize = 15f
            setTextColor(0xFF000000.toInt())
            setBackgroundColor(0xFFFFFFFF.toInt())
            setOnClickListener { if (isVideoMode) toggleRecording() else takePhoto() }
        }
        enhancementSwitch = Switch(this).apply {
            text = "Natural Smart Processing (offline)"
            textSize = 11f
            setTextColor(0xFFE0E0E0.toInt())
            isChecked = true
            setOnCheckedChangeListener { _, checked -> smartNaturalProcessing = checked }
        }
        aiInfoText = TextView(this).apply {
            text = "AI ON-DEVICE + CLOUD: MODEL / SERVER BELUM DIHUBUNGKAN"
            textSize = 8f
            setTextColor(0xFF9E9E9E.toInt())
            gravity = Gravity.CENTER
        }
        controls.addView(zoomRow, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = 2 })
        controls.addView(zoomText, LinearLayout.LayoutParams(MATCH, 22))
        controls.addView(zoomSlider, LinearLayout.LayoutParams(MATCH, 34))
        controls.addView(exposureText, LinearLayout.LayoutParams(MATCH, 20))
        controls.addView(exposureSlider, LinearLayout.LayoutParams(MATCH, 30))
        controls.addView(modeButton, LinearLayout.LayoutParams(MATCH, 42).apply { topMargin = 3; bottomMargin = 6 })
        controls.addView(captureButton, LinearLayout.LayoutParams(MATCH, 54).apply { bottomMargin = 4 })
        controls.addView(enhancementSwitch, LinearLayout.LayoutParams(MATCH, 34))
        controls.addView(aiInfoText, LinearLayout.LayoutParams(MATCH, 18))

        root.addView(header)
        root.addView(previewView, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(controls)
        setContentView(root)
    }

    private fun smallButton(label: String) = Button(this).apply {
        text = label
        textSize = 11f
        isAllCaps = false
        setTextColor(0xFFFFFFFF.toInt())
        setBackgroundColor(0xFF242424.toInt())
    }

    private fun requestCameraPermission() {
        val permissions = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT <= 28) permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) startCamera() else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                val previewBuilder = Preview.Builder()
                val preview = previewBuilder.build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA

                val image = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()
                val quality = QualitySelector.from(
                    Quality.FHD,
                    FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD)
                )
                val recorder = Recorder.Builder().setQualitySelector(quality).build()
                val videoBuilder = VideoCapture.Builder(recorder)
                // Best-effort request: actual stabilization depends on camera HAL/device support.
                Camera2Interop.Extender(videoBuilder).setCaptureRequestOption(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                )
                val video = videoBuilder.build()

                provider.unbindAll()
                camera = provider.bindToLifecycle(this, selector, preview, image, video)
                imageCapture = image
                videoCapture = video
                updateZoomRange()
                updateExposureRange()
            } catch (e: Exception) {
                toast("Kamera tidak dapat dibuka: ${e.localizedMessage ?: "perangkat tidak mendukung kombinasi kamera ini"}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun updateZoomRange() {
        val state = camera?.cameraInfo?.zoomState?.value ?: return
        val min = state.minZoomRatio
        val max = state.maxZoomRatio
        val start = selectedZoom.coerceIn(min, max)
        applyZoom(start)
        zoomText.text = "ZOOM ${String.format(Locale.US, "%.1f", start)}x  ·  ${String.format(Locale.US, "%.1f", min)}–${String.format(Locale.US, "%.1f", max)}x"
    }

    private fun animateZoomTo(requested: Float) {
        val state = camera?.cameraInfo?.zoomState?.value ?: return
        val target = requested.coerceIn(state.minZoomRatio, state.maxZoomRatio)
        zoomAnimator?.cancel()
        val start = selectedZoom.coerceIn(state.minZoomRatio, state.maxZoomRatio)
        zoomAnimator = ValueAnimator.ofFloat(start, target).apply {
            duration = 220L
            addUpdateListener { animation -> applyZoom(animation.animatedValue as Float) }
            start()
        }
    }

    private fun applyZoom(requested: Float, updateSlider: Boolean = true) {
        val state = camera?.cameraInfo?.zoomState?.value
        val min = state?.minZoomRatio ?: 1f
        val max = state?.maxZoomRatio ?: 1f
        val ratio = requested.coerceIn(min, max)
        selectedZoom = ratio
        camera?.cameraControl?.setZoomRatio(ratio)
        zoomText.text = "ZOOM ${String.format(Locale.US, "%.1f", ratio)}x"
        if (updateSlider && max > min) {
            suppressZoomCallback = true
            zoomSlider.progress = (((ratio - min) / (max - min)) * 100f).roundToInt()
            suppressZoomCallback = false
        }
    }

    private fun updateExposureRange() {
        val state: ExposureState = camera?.cameraInfo?.exposureState ?: return
        val range = state.exposureCompensationRange
        exposureText.text = "EXPOSURE  ${state.exposureCompensationIndex}  (${range.lower}…${range.upper})"
    }

    private fun takePhoto() {
        val capture = imageCapture ?: run { toast("Kamera sedang disiapkan"); return }
        val name = "AZAM_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AZAM CAMERA")
        }
        val output = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).build()
        capture.takePicture(output, ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                val uri = result.savedUri
                if (uri != null && smartNaturalProcessing) {
                    Thread {
                        val ok = applyNaturalProcessing(uri)
                        runOnUiThread {
                            toast(if (ok) "Foto tersimpan · Natural processing diterapkan" else "Foto tersimpan · pemrosesan dilewati")
                        }
                    }.start()
                } else {
                    toast("Foto tersimpan di Galeri")
                }
            }
            override fun onError(exception: ImageCaptureException) = toast("Gagal mengambil foto: ${exception.message}")
        })
    }

    // Gentle, deterministic local image tuning. This is conventional image processing,
    // not an AI model; it keeps the original dimensions and is intentionally subtle.
    private fun applyNaturalProcessing(uri: Uri): Boolean {
        return try {
            val source = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return false
            val width = source.width
            val height = source.height
            // Avoid large temporary allocations on high-resolution 50 MP captures.
            if (width.toLong() * height.toLong() > 8_000_000L) { source.recycle(); return false }
            val pixels = IntArray(width * height)
            source.getPixels(pixels, 0, width, 0, 0, width, height)
            for (i in pixels.indices) {
                val c = pixels[i]
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                fun tune(v: Int): Int = (((v - 128) * 1.035f) + 128).toInt().coerceIn(0, 255)
                pixels[i] = Color.argb(Color.alpha(c), tune(r), tune(g), tune(b))
            }
            val enhanced = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            enhanced.setPixels(pixels, 0, width, 0, 0, width, height)
            val saved = contentResolver.openOutputStream(uri, "wt")?.use { out ->
                enhanced.compress(Bitmap.CompressFormat.JPEG, 96, out)
            } ?: false
            source.recycle()
            enhanced.recycle()
            saved
        } catch (_: Exception) {
            false
        }
    }

    private fun toggleRecording() {
        if (recording != null) {
            recording?.stop()
            captureButton.text = "●  START VIDEO"
            return
        }
        val capture = videoCapture ?: run { toast("Video belum siap"); return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
            return
        }
        val name = "AZAM_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/AZAM CAMERA")
        }
        val output = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values).build()
        recording = capture.output.prepareRecording(this, output)
            .withAudioEnabled()
            .start(ContextCompat.getMainExecutor(this)) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> {
                        captureButton.text = "■  STOP VIDEO"
                        toast("Perekaman dimulai")
                    }
                    is VideoRecordEvent.Finalize -> {
                        recording = null
                        captureButton.text = "●  START VIDEO"
                        if (event.hasError()) toast("Video gagal disimpan") else toast("Video tersimpan di Galeri")
                    }
                }
            }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        recording?.stop()
        zoomAnimator?.cancel()
        cameraProvider?.unbindAll()
        super.onDestroy()
    }

    companion object {
        private const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
        private const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
    }
}
