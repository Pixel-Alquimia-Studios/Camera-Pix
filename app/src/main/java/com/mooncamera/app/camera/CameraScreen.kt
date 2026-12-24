package com.mooncamera.app.camera

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShutterSpeed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mooncamera.app.model.CameraMode
import com.mooncamera.app.model.CameraPreset
import com.mooncamera.app.model.GridType
import com.mooncamera.app.model.PresetStorage
import com.mooncamera.app.model.TimerOption
import com.mooncamera.app.model.kelvinToRggb
import com.mooncamera.app.ui.CameraInspectorDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val EFFECTIVE_MAX_ZOOM = 60f

private data class BackLensOption(
    val cameraId: String,
    val focalLengthMm: Float,
    val label: String
)

private val SHUTTER_PRESETS_NS = listOf(
    1_000_000L to "1/1000s",
    2_000_000L to "1/500s",
    4_000_000L to "1/250s",
    8_000_000L to "1/125s",
    16_666_666L to "1/60s",
    33_333_333L to "1/30s",
    66_666_666L to "1/15s",
    125_000_000L to "1/8s",
    250_000_000L to "1/4s",
    500_000_000L to "1/2s",
    1_000_000_000L to "1.0s"
)

@Composable
fun CameraScreen(
    nightVision: Boolean,
    onToggleNightVision: () -> Unit,
    volumeShutterFlow: SharedFlow<Unit>
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val motionState = rememberDeviceMotionState()

    var camera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    // Mode & Modular Carousel state
    var currentMode by remember { mutableStateOf(CameraMode.MOON) }
    var hiddenModes by remember { mutableStateOf(PresetStorage.loadHiddenModes(context)) }
    val visibleModes = remember(hiddenModes) {
        CameraMode.entries.filter { it !in hiddenModes }.ifEmpty { listOf(CameraMode.PHOTO) }
    }

    // Overlays & Tools
    var gridType by remember { mutableStateOf(GridType.CROSSHAIR) }
    var showHorizonLevel by remember { mutableStateOf(true) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showInspectorDialog by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }

    // Presets
    var presets by remember { mutableStateOf(PresetStorage.loadPresets(context)) }

    // Available back lenses
    var backLenses by remember { mutableStateOf<List<BackLensOption>>(emptyList()) }
    var selectedCameraId by remember { mutableStateOf<String?>(null) }

    // Zoom state (hardware + software digital up to 60x)
    var minZoomRatio by remember { mutableFloatStateOf(1f) }
    var hardwareMaxZoom by remember { mutableFloatStateOf(10f) }
    var desiredZoom by remember { mutableFloatStateOf(1f) }

    val effectiveMaxZoom = max(hardwareMaxZoom, EFFECTIVE_MAX_ZOOM)
    val digitalScale = if (desiredZoom > hardwareMaxZoom && hardwareMaxZoom > 0f) {
        (desiredZoom / hardwareMaxZoom).coerceAtLeast(1f)
    } else {
        1f
    }

    // Camera2 manual capabilities
    var manualExposureSupported by remember { mutableStateOf(false) }
    var minExposureTimeNs by remember { mutableLongStateOf(1_000_000L) }
    var maxExposureTimeNs by remember { mutableLongStateOf(1_000_000_000L) }
    var minIso by remember { mutableIntStateOf(100) }
    var maxIso by remember { mutableIntStateOf(3200) }
    var minFocusDistance by remember { mutableFloatStateOf(10.0f) }

    // Pro / Moon manual parameters
    var shutterIndex by remember { mutableIntStateOf(2) } // 1/250s
    var manualIso by remember { mutableIntStateOf(100) }
    var wbKelvin by remember { mutableIntStateOf(0) } // 0 = Auto WB
    var manualFocusEnabled by remember { mutableStateOf(true) }
    var focusDistance by remember { mutableFloatStateOf(0.0f) } // 0.0f = infinity

    // Moon v2 special tools
    var timerOption by remember { mutableStateOf(TimerOption.TWO) }
    var gyroTriggerEnabled by remember { mutableStateOf(false) }
    var stackingEnabled by remember { mutableStateOf(true) }
    var antiHaloEnabled by remember { mutableStateOf(true) }
    var enhanceDetail by remember { mutableStateOf(true) }

    // Fallback EV compensation for Foto mode
    var exposureSupported by remember { mutableStateOf(false) }
    var minExposureIndex by remember { mutableIntStateOf(0) }
    var maxExposureIndex by remember { mutableIntStateOf(0) }
    var exposureStepEv by remember { mutableFloatStateOf(0.5f) }
    var currentExposureIndex by remember { mutableIntStateOf(0) }

    // Tap-to-focus & capture status
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var isCapturing by remember { mutableStateOf(false) }
    var captureStatusText by remember { mutableStateOf<String?>(null) }
    var countdownSeconds by remember { mutableIntStateOf(0) }
    var showShutterFlash by remember { mutableStateOf(false) }
    var lastPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var lastPhotoBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        }
    }

    fun applyZoom(targetZoom: Float) {
        val clamped = targetZoom.coerceIn(minZoomRatio, effectiveMaxZoom)
        desiredZoom = clamped
        val hwZoom = clamped.coerceIn(minZoomRatio, hardwareMaxZoom)
        camera?.cameraControl?.setZoomRatio(hwZoom)
    }

    val isManualMode = currentMode == CameraMode.MOON || currentMode == CameraMode.PRO

    @OptIn(ExperimentalCamera2Interop::class)
    fun applyCamera2Settings(cam: Camera?) {
        cam ?: return
        val cam2Control = Camera2CameraControl.from(cam.cameraControl)
        val builder = CaptureRequestOptions.Builder()

        if (isManualMode && manualExposureSupported) {
            val shutterNs = SHUTTER_PRESETS_NS[shutterIndex].first
                .coerceIn(minExposureTimeNs, maxExposureTimeNs)
            val iso = manualIso.coerceIn(minIso, maxIso)
            builder
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    CameraMetadata.CONTROL_AE_MODE_OFF
                )
                .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, shutterNs)
                .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
        } else {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CameraMetadata.CONTROL_AE_MODE_ON
            )
        }

        if (isManualMode && wbKelvin > 0) {
            builder
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_AWB_MODE,
                    CameraMetadata.CONTROL_AWB_MODE_OFF
                )
                .setCaptureRequestOption(
                    CaptureRequest.COLOR_CORRECTION_MODE,
                    CameraMetadata.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX
                )
                .setCaptureRequestOption(
                    CaptureRequest.COLOR_CORRECTION_GAINS,
                    kelvinToRggb(wbKelvin)
                )
        } else {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AWB_MODE,
                CameraMetadata.CONTROL_AWB_MODE_AUTO
            )
        }

        if (isManualMode && manualFocusEnabled) {
            builder
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CameraMetadata.CONTROL_AF_MODE_OFF
                )
                .setCaptureRequestOption(
                    CaptureRequest.LENS_FOCUS_DISTANCE,
                    focusDistance.coerceIn(0f, minFocusDistance)
                )
        } else {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
        }

        cam2Control.setCaptureRequestOptions(builder.build())
    }

    // Bind CameraX
    LaunchedEffect(lifecycleOwner, selectedCameraId) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            if (backLenses.isEmpty()) {
                backLenses = discoverBackLenses(cameraProvider.availableCameraInfos)
            }

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()

            val cameraSelector = buildCameraSelector(selectedCameraId)

            try {
                cameraProvider.unbindAll()
                val boundCamera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    preview,
                    capture
                )
                camera = boundCamera
                imageCapture = capture

                readCamera2Capabilities(boundCamera) { aeManual, expRange, isoRange, minFocusDist ->
                    manualExposureSupported = aeManual
                    if (expRange != null) {
                        minExposureTimeNs = expRange.lower
                        maxExposureTimeNs = expRange.upper
                    }
                    if (isoRange != null) {
                        minIso = isoRange.lower
                        maxIso = isoRange.upper
                        manualIso = manualIso.coerceIn(minIso, maxIso)
                    }
                    minFocusDistance = minFocusDist
                }

                val exposureState = boundCamera.cameraInfo.exposureState
                exposureSupported = exposureState.isExposureCompensationSupported
                if (exposureSupported) {
                    minExposureIndex = exposureState.exposureCompensationRange.lower
                    maxExposureIndex = exposureState.exposureCompensationRange.upper
                    exposureStepEv = exposureState.exposureCompensationStep.toFloat()
                    currentExposureIndex = exposureState.exposureCompensationIndex
                }

                applyCamera2Settings(boundCamera)
            } catch (e: Exception) {
                Log.e("CameraPix", "Error al iniciar la cámara", e)
                Toast.makeText(context, "Error al iniciar cámara: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    LaunchedEffect(
        currentMode, shutterIndex, manualIso, wbKelvin, manualFocusEnabled, focusDistance, camera
    ) {
        applyCamera2Settings(camera)
    }

    // Observe hardware ZoomState
    DisposableEffect(camera, lifecycleOwner) {
        val cam = camera
        if (cam == null) {
            onDispose { }
        } else {
            val observer = Observer<androidx.camera.core.ZoomState> { state ->
                minZoomRatio = state.minZoomRatio
                hardwareMaxZoom = state.maxZoomRatio
            }
            cam.cameraInfo.zoomState.observe(lifecycleOwner, observer)
            onDispose {
                cam.cameraInfo.zoomState.removeObserver(observer)
            }
        }
    }

    // Pinch-to-zoom & tap-to-focus
    DisposableEffect(camera, minZoomRatio, hardwareMaxZoom, manualFocusEnabled, currentMode) {
        val scaleDetector = ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    applyZoom(desiredZoom * detector.scaleFactor)
                    return true
                }
            }
        )

        var downX = 0f
        var downY = 0f
        var isMultiTouch = false

        previewView.setOnTouchListener { view, event ->
            scaleDetector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    isMultiTouch = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> isMultiTouch = true
                MotionEvent.ACTION_UP -> {
                    if (!isMultiTouch && !scaleDetector.isInProgress) {
                        val dx = event.x - downX
                        val dy = event.y - downY
                        if (dx * dx + dy * dy < 400f) {
                            if (manualFocusEnabled) manualFocusEnabled = false
                            focusPoint = Offset(event.x, event.y)
                            val factory = previewView.meteringPointFactory
                            val point = factory.createPoint(event.x, event.y)
                            val action = FocusMeteringAction.Builder(
                                point,
                                FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                            )
                                .setAutoCancelDuration(4, TimeUnit.SECONDS)
                                .build()
                            camera?.cameraControl?.startFocusAndMetering(action)
                        }
                    }
                    view.performClick()
                }
            }
            true
        }

        onDispose { previewView.setOnTouchListener(null) }
    }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1500)
            focusPoint = null
        }
    }

    LaunchedEffect(lastPhotoUri) {
        val uri = lastPhotoUri ?: return@LaunchedEffect
        lastPhotoBitmap = withContext(Dispatchers.IO) { loadThumbnail(context, uri) }
    }

    fun triggerCapture() {
        val capture = imageCapture ?: return
        if (isCapturing) return
        isCapturing = true

        coroutineScope.launch {
            try {
                // 1. Timer countdown (in Moon mode or if selected)
                val timerSec = if (currentMode == CameraMode.MOON) timerOption.seconds else 0
                if (timerSec > 0) {
                    for (s in timerSec downTo 1) {
                        countdownSeconds = s
                        delay(1000)
                    }
                    countdownSeconds = 0
                }

                // 2. Gyro Trigger (wait up to 2.5s for steady hands)
                if (currentMode == CameraMode.MOON && gyroTriggerEnabled) {
                    captureStatusText = "Esperando quietud..."
                    val deadline = System.currentTimeMillis() + 2500L
                    while (!motionState.isSteady && System.currentTimeMillis() < deadline) {
                        delay(60)
                    }
                }

                // 3. Capture single or burst stack
                val useStack = currentMode == CameraMode.MOON && stackingEnabled
                val frameCount = if (useStack) 5 else 1

                if (frameCount == 1 && digitalScale <= 1.01f && currentMode != CameraMode.MOON) {
                    showShutterFlash = true
                    delay(100)
                    showShutterFlash = false
                    val uri = captureSingleToMediaStore(context, capture)
                    lastPhotoUri = uri
                    Toast.makeText(context, "Foto guardada en Galería", Toast.LENGTH_SHORT).show()
                } else {
                    val tempFiles = mutableListOf<File>()
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())

                    for (i in 0 until frameCount) {
                        if (frameCount > 1) {
                            captureStatusText = "Apilando ${i + 1}/$frameCount..."
                        } else {
                            captureStatusText = "Procesando..."
                        }
                        if (i == 0) {
                            showShutterFlash = true
                            delay(90)
                            showShutterFlash = false
                        }
                        val temp = File(context.cacheDir, "pix_${stamp}_$i.jpg")
                        captureToFile(context, capture, temp)
                        tempFiles.add(temp)
                    }

                    captureStatusText = if (frameCount > 1) "Alineando cráteres..." else "Guardando..."
                    val savedUri = withContext(Dispatchers.IO) {
                        val bitmaps = tempFiles.map { file ->
                            BurstProcessor.decodeOrientedAndCropped(file, digitalScale)
                        }
                        tempFiles.forEach { it.delete() }

                        var result = if (bitmaps.size > 1) {
                            BurstProcessor.stackFrames(bitmaps)
                        } else {
                            bitmaps.first()
                        }

                        if (currentMode == CameraMode.MOON && antiHaloEnabled) {
                            val cleaned = BurstProcessor.removeChromaticHalo(result)
                            if (cleaned != result) result.recycle()
                            result = cleaned
                        }

                        if (currentMode == CameraMode.MOON && enhanceDetail) {
                            val sharpened = BurstProcessor.enhanceMoonDetail(result)
                            if (sharpened != result) result.recycle()
                            result = sharpened
                        }

                        val uri = saveBitmapToMediaStore(context, result, stamp)
                        result.recycle()
                        uri
                    }
                    lastPhotoUri = savedUri
                    Toast.makeText(context, "Foto guardada en Galería", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e("CameraPix", "Error al capturar", e)
                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                countdownSeconds = 0
                captureStatusText = null
                isCapturing = false
            }
        }
    }

    // Listen to physical volume buttons for zero-shake shutter
    LaunchedEffect(volumeShutterFlow) {
        volumeShutterFlow.collect {
            triggerCapture()
        }
    }

    fun switchMode(mode: CameraMode) {
        currentMode = mode
        when (mode) {
            CameraMode.MOON -> {
                gridType = GridType.CROSSHAIR
                manualFocusEnabled = true
                focusDistance = 0.0f
                shutterIndex = 2 // 1/250s
                manualIso = 100.coerceIn(minIso, maxIso)
            }
            CameraMode.PRO -> {
                manualFocusEnabled = false
            }
            CameraMode.PHOTO -> {
                manualFocusEnabled = false
                if (gridType == GridType.CROSSHAIR) gridType = GridType.THIRDS
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .systemBarsPadding()
    ) {
        // Camera Preview with real-time software digital zoom scale
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
        ) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = digitalScale,
                        scaleY = digitalScale
                    )
            )
        }

        // Grids & Reticles
        if (gridType != GridType.NONE) {
            val accentColor = MaterialTheme.colorScheme.primary
            Canvas(modifier = Modifier.fillMaxSize()) {
                when (gridType) {
                    GridType.THIRDS -> {
                        val lineColor = Color.White.copy(alpha = 0.35f)
                        val w3 = size.width / 3f
                        val h3 = size.height / 3f
                        drawLine(lineColor, Offset(w3, 0f), Offset(w3, size.height), strokeWidth = 1.dp.toPx())
                        drawLine(lineColor, Offset(w3 * 2, 0f), Offset(w3 * 2, size.height), strokeWidth = 1.dp.toPx())
                        drawLine(lineColor, Offset(0f, h3), Offset(size.width, h3), strokeWidth = 1.dp.toPx())
                        drawLine(lineColor, Offset(0f, h3 * 2), Offset(size.width, h3 * 2), strokeWidth = 1.dp.toPx())
                    }
                    GridType.CROSSHAIR -> {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val radius = 56.dp.toPx()
                        val len = 14.dp.toPx()
                        val color = accentColor.copy(alpha = 0.65f)
                        drawCircle(color = color, radius = radius, center = center, style = Stroke(1.5.dp.toPx()))
                        drawLine(color, Offset(center.x - radius - len, center.y), Offset(center.x - radius + 4.dp.toPx(), center.y), strokeWidth = 1.5.dp.toPx())
                        drawLine(color, Offset(center.x + radius - 4.dp.toPx(), center.y), Offset(center.x + radius + len, center.y), strokeWidth = 1.5.dp.toPx())
                        drawLine(color, Offset(center.x, center.y - radius - len), Offset(center.x, center.y - radius + 4.dp.toPx()), strokeWidth = 1.5.dp.toPx())
                        drawLine(color, Offset(center.x, center.y + radius - 4.dp.toPx()), Offset(center.x, center.y + radius + len), strokeWidth = 1.5.dp.toPx())
                    }
                    GridType.NONE -> Unit
                }
            }
        }

        // Artificial Horizon Level Indicator
        if (showHorizonLevel) {
            val isLevel = abs(motionState.rollDegrees) < 1.5f
            val levelColor = if (isLevel) Color(0xFF66BB6A) else Color.White.copy(alpha = 0.45f)
            Canvas(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(120.dp)
                    .graphicsLayer(rotationZ = -motionState.rollDegrees)
            ) {
                val cy = size.height / 2f
                drawLine(levelColor, Offset(0f, cy), Offset(28.dp.toPx(), cy), strokeWidth = 2.dp.toPx())
                drawLine(levelColor, Offset(size.width - 28.dp.toPx(), cy), Offset(size.width, cy), strokeWidth = 2.dp.toPx())
            }
        }

        // PiP Radar de Encuadre when zoom >= 15x
        if (desiredZoom >= 15f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 92.dp, end = 14.dp)
                    .size(84.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.8f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                val boxFraction = (1f / digitalScale).coerceIn(0.18f, 0.85f)
                val primary = MaterialTheme.colorScheme.primary
                Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                    drawRect(color = Color.White.copy(alpha = 0.2f), style = Stroke(1.dp.toPx()))
                    val rw = size.width * boxFraction
                    val rh = size.height * boxFraction
                    drawRect(
                        color = primary,
                        topLeft = Offset((size.width - rw) / 2f, (size.height - rh) / 2f),
                        size = Size(rw, rh),
                        style = Stroke(1.5.dp.toPx())
                    )
                }
                Text(
                    text = "RADAR ${desiredZoom.roundToInt()}x",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
                )
            }
        }

        // Tap-to-focus ring
        focusPoint?.let { pt ->
            val density = LocalDensity.current
            val ringSize = 68.dp
            val halfPx = with(density) { (ringSize / 2).toPx().roundToInt() }
            Box(
                modifier = Modifier
                    .offset { IntOffset(pt.x.roundToInt() - halfPx, pt.y.roundToInt() - halfPx) }
                    .size(ringSize)
                    .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
            )
        }

        // Countdown overlay
        if (countdownSeconds > 0) {
            Text(
                text = "$countdownSeconds",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 72.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Capture / Stacking status pill
        captureStatusText?.let { status ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = 150.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = status,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        }

        // Shutter flash overlay
        AnimatedVisibility(
            visible = showShutterFlash,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f)))
        }

        // TOP BAR
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = 0.52f))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Zoom Badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    val digitalSuffix = if (digitalScale > 1.01f) " Digital" else ""
                    Text(
                        text = String.format(Locale.US, "%.1fx / %.0fx%s", desiredZoom, effectiveMaxZoom, digitalSuffix),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Quick Top Tools
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (currentMode == CameraMode.MOON) {
                        // Timer chip
                        SmallToggleChip(
                            text = timerOption.label,
                            active = timerOption != TimerOption.OFF,
                            icon = Icons.Default.Timer,
                            onClick = {
                                val nextIdx = (TimerOption.entries.indexOf(timerOption) + 1) % TimerOption.entries.size
                                timerOption = TimerOption.entries[nextIdx]
                            }
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        // Gyro Trigger chip
                        SmallToggleChip(
                            text = "Quieto",
                            active = gyroTriggerEnabled,
                            icon = Icons.Default.Vibration,
                            onClick = { gyroTriggerEnabled = !gyroTriggerEnabled }
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        // Stacking 5x chip
                        SmallToggleChip(
                            text = "5x",
                            active = stackingEnabled,
                            icon = Icons.Default.Layers,
                            onClick = { stackingEnabled = !stackingEnabled }
                        )
                    }

                    if (isManualMode) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (manualFocusEnabled) MaterialTheme.colorScheme.primary
                                    else Color.White.copy(alpha = 0.15f)
                                )
                                .clickable {
                                    manualFocusEnabled = !manualFocusEnabled
                                    if (manualFocusEnabled) focusDistance = 0.0f
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (manualFocusEnabled) "MF ∞" else "AF",
                                color = if (manualFocusEnabled) Color.Black else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            val nextIdx = (GridType.entries.indexOf(gridType) + 1) % GridType.entries.size
                            gridType = GridType.entries[nextIdx]
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.GridOn,
                            contentDescription = "Cuadrícula",
                            tint = if (gridType != GridType.NONE) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = { showSettingsDialog = true },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Ajustes",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Secondary Moon Toggles + Back Lens Selector
            if (currentMode == CameraMode.MOON) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallToggleChip(
                        text = "Anti-Halo",
                        active = antiHaloEnabled,
                        icon = Icons.Default.CenterFocusStrong,
                        onClick = { antiHaloEnabled = !antiHaloEnabled }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    SmallToggleChip(
                        text = "Nitidez Cráter",
                        active = enhanceDetail,
                        icon = Icons.Default.AutoFixHigh,
                        onClick = { enhanceDetail = !enhanceDetail }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    SmallToggleChip(
                        text = "Visión Roja",
                        active = nightVision,
                        icon = Icons.Default.NightsStay,
                        onClick = onToggleNightVision
                    )
                }
            }

            if (backLenses.size > 1) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    backLenses.forEachIndexed { index, lens ->
                        val isSelected = selectedCameraId == lens.cameraId ||
                            (selectedCameraId == null && index == 0)
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary
                                    else Color.White.copy(alpha = 0.16f)
                                )
                                .clickable {
                                    selectedCameraId = lens.cameraId
                                    desiredZoom = 1f
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = lens.label,
                                color = if (isSelected) Color.Black else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // BOTTOM CONTROLS PANEL
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Pro Presets Bar
            if (currentMode == CameraMode.PRO) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    presets.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable {
                                    shutterIndex = preset.shutterIndex.coerceIn(0, SHUTTER_PRESETS_NS.lastIndex)
                                    manualIso = preset.iso.coerceIn(minIso, maxIso)
                                    wbKelvin = preset.kelvin
                                    manualFocusEnabled = preset.manualFocus
                                    focusDistance = preset.focusDistance
                                    Toast.makeText(context, "Preset: ${preset.name}", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(text = preset.name, color = Color.White, fontSize = 11.sp)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                            .clickable { showSavePresetDialog = true }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.BookmarkAdd,
                                contentDescription = "Guardar Preset",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Guardar", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
            }

            // Manual Shutter & ISO (Moon + Pro)
            if (isManualMode && manualExposureSupported) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ShutterSpeed,
                        contentDescription = "Velocidad",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = SHUTTER_PRESETS_NS[shutterIndex].second,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(52.dp)
                    )
                    Slider(
                        value = shutterIndex.toFloat(),
                        onValueChange = { shutterIndex = it.roundToInt().coerceIn(0, SHUTTER_PRESETS_NS.lastIndex) },
                        valueRange = 0f..SHUTTER_PRESETS_NS.lastIndex.toFloat(),
                        steps = SHUTTER_PRESETS_NS.size - 2,
                        modifier = Modifier.weight(1f).height(30.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Brightness6,
                        contentDescription = "ISO",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "ISO $manualIso",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(52.dp)
                    )
                    val maxSliderIso = maxIso.coerceAtMost(3200).coerceAtLeast(minIso + 50)
                    Slider(
                        value = manualIso.toFloat(),
                        onValueChange = {
                            manualIso = ((it / 50f).roundToInt() * 50).coerceIn(minIso, maxSliderIso)
                        },
                        valueRange = minIso.toFloat()..maxSliderIso.toFloat(),
                        modifier = Modifier.weight(1f).height(30.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }

                // WB Kelvin slider in Pro mode
                if (currentMode == CameraMode.PRO) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.WbSunny,
                            contentDescription = "WB",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (wbKelvin == 0) "AWB" else "${wbKelvin}K",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(52.dp)
                        )
                        Slider(
                            value = if (wbKelvin == 0) 2400f else wbKelvin.toFloat(),
                            onValueChange = { v ->
                                wbKelvin = if (v < 2500f) 0 else ((v / 100f).roundToInt() * 100).coerceIn(2500, 7500)
                            },
                            valueRange = 2400f..7500f,
                            modifier = Modifier.weight(1f).height(30.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.secondary,
                                activeTrackColor = MaterialTheme.colorScheme.secondary
                            )
                        )
                    }
                }
            } else if (exposureSupported && maxExposureIndex > minExposureIndex) {
                // Quick EV slider in Foto mode
                val evValue = currentExposureIndex * exposureStepEv
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Brightness6,
                        contentDescription = "Exposición",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = String.format(Locale.US, "%+.1f EV", evValue),
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier.width(52.dp)
                    )
                    Slider(
                        value = currentExposureIndex.toFloat(),
                        onValueChange = { value ->
                            val idx = value.roundToInt().coerceIn(minExposureIndex, maxExposureIndex)
                            currentExposureIndex = idx
                            camera?.cameraControl?.setExposureCompensationIndex(idx)
                        },
                        valueRange = minExposureIndex.toFloat()..maxExposureIndex.toFloat(),
                        modifier = Modifier.weight(1f).height(30.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }

            // Fine Infinity Focus slider when MF is active
            if (isManualMode && manualFocusEnabled) {
                val maxFineFocus = minFocusDistance.coerceAtMost(1.0f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format(Locale.US, "Foco %.2f", focusDistance),
                        color = MaterialTheme.colorScheme.secondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(58.dp)
                    )
                    Slider(
                        value = focusDistance.coerceIn(0f, maxFineFocus),
                        onValueChange = { focusDistance = it },
                        valueRange = 0f..maxFineFocus,
                        modifier = Modifier.weight(1f).height(30.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.secondary,
                            activeTrackColor = MaterialTheme.colorScheme.secondary
                        )
                    )
                }
            }

            // Quick Zoom Presets (1x..60x)
            val presetsZoom = remember(minZoomRatio, effectiveMaxZoom) {
                listOf(1f to "1x", 5f to "5x", 10f to "10x", 30f to "30x", effectiveMaxZoom to "60x")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                presetsZoom.forEach { (ratio, label) ->
                    val isSelected = abs(desiredZoom - ratio) < (if (ratio >= 10f) 1.5f else 0.3f)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else Color.White.copy(alpha = 0.15f)
                            )
                            .clickable { applyZoom(ratio) }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) Color.Black else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Quadratic Zoom Slider
            val sliderProgress = remember(desiredZoom, minZoomRatio, effectiveMaxZoom) {
                val span = (effectiveMaxZoom - minZoomRatio).coerceAtLeast(1f)
                sqrt(((desiredZoom - minZoomRatio) / span).coerceIn(0f, 1f))
            }

            Slider(
                value = sliderProgress,
                onValueChange = { t ->
                    val span = (effectiveMaxZoom - minZoomRatio).coerceAtLeast(1f)
                    applyZoom(minZoomRatio + span * (t * t))
                },
                valueRange = 0f..1f,
                modifier = Modifier.fillMaxWidth().height(28.dp),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                )
            )

            // Modular Mode Carousel
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                visibleModes.forEach { mode ->
                    val selected = mode == currentMode
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                else Color.Transparent
                            )
                            .clickable { switchMode(mode) }
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = mode.label,
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            // Capture Row: Thumbnail | Shutter | Night Vision Quick Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.15f))
                        .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        .clickable(enabled = lastPhotoUri != null) {
                            lastPhotoUri?.let { uri ->
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, "image/*")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = lastPhotoBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Última foto",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.PhotoLibrary,
                            contentDescription = "Galería",
                            tint = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                val shutterAlpha by animateFloatAsState(if (isCapturing) 0.5f else 1f, label = "shutter")
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .alpha(shutterAlpha)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (isManualMode) MaterialTheme.colorScheme.primary else Color.White)
                        .clickable(enabled = !isCapturing && imageCapture != null) { triggerCapture() },
                    contentAlignment = Alignment.Center
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            color = Color.Black,
                            strokeWidth = 3.dp
                        )
                    }
                }

                Spacer(modifier = Modifier.size(50.dp))
            }
        }
    }

    // Settings / Modularity Dialog
    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Ajustes de Camera Pix", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleNightVision() }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = nightVision, onCheckedChange = { onToggleNightVision() })
                        Text("Modo Visión Nocturna (UI Roja)")
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showHorizonLevel = !showHorizonLevel }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = showHorizonLevel, onCheckedChange = { showHorizonLevel = it })
                        Text("Nivel de horizonte artificial")
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Modos visibles en carrusel:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    CameraMode.entries.forEach { mode ->
                        val isVisible = mode !in hiddenModes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val next = hiddenModes.toMutableSet()
                                    if (isVisible && visibleModes.size > 1) {
                                        next.add(mode)
                                    } else {
                                        next.remove(mode)
                                    }
                                    hiddenModes = next
                                    PresetStorage.saveHiddenModes(context, next)
                                    if (currentMode in next) {
                                        switchMode(CameraMode.entries.first { it !in next })
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = isVisible, onCheckedChange = null)
                            Text(mode.label)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    TextButton(
                        onClick = {
                            showSettingsDialog = false
                            showInspectorDialog = true
                        }
                    ) {
                        Text("Abrir Camera2 Inspector (Hardware)")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettingsDialog = false }) {
                    Text("Listo")
                }
            }
        )
    }

    // Save Preset Dialog
    if (showSavePresetDialog) {
        var presetName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text("Guardar Preset Pro") },
            text = {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text("Nombre (ej. Luna Nítida)") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = presetName.trim()
                        if (trimmed.isNotEmpty()) {
                            val newPreset = CameraPreset(
                                name = trimmed,
                                shutterIndex = shutterIndex,
                                iso = manualIso,
                                kelvin = wbKelvin,
                                manualFocus = manualFocusEnabled,
                                focusDistance = focusDistance
                            )
                            val updated = presets + newPreset
                            presets = updated
                            PresetStorage.savePresets(context, updated)
                            Toast.makeText(context, "Preset guardado", Toast.LENGTH_SHORT).show()
                        }
                        showSavePresetDialog = false
                    }
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (showInspectorDialog) {
        CameraInspectorDialog(onDismiss = { showInspectorDialog = false })
    }
}

@Composable
private fun SmallToggleChip(
    text: String,
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (active) MaterialTheme.colorScheme.primary
                else Color.White.copy(alpha = 0.14f)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = text,
            tint = if (active) Color.Black else Color.White,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = text,
            color = if (active) Color.Black else Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@OptIn(ExperimentalCamera2Interop::class)
private fun readCamera2Capabilities(
    boundCamera: Camera,
    onCapabilities: (
        aeManualSupported: Boolean,
        exposureRange: android.util.Range<Long>?,
        isoRange: android.util.Range<Int>?,
        minFocusDist: Float
    ) -> Unit
) {
    val cam2Info = Camera2CameraInfo.from(boundCamera.cameraInfo)
    val aeModes = cam2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES)
    val aeManual = aeModes?.contains(CameraMetadata.CONTROL_AE_MODE_OFF) == true
    val expRange = cam2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
    val isoRange = cam2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
    val minFocus = cam2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 10f
    onCapabilities(aeManual, expRange, isoRange, minFocus)
}

@OptIn(ExperimentalCamera2Interop::class)
private fun discoverBackLenses(cameraInfos: List<CameraInfo>): List<BackLensOption> {
    return cameraInfos.mapNotNull { info ->
        val cam2 = Camera2CameraInfo.from(info)
        val facing = cam2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
        if (facing != CameraCharacteristics.LENS_FACING_BACK) return@mapNotNull null
        val focal = cam2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            ?.firstOrNull() ?: 0f
        BackLensOption(cameraId = cam2.cameraId, focalLengthMm = focal, label = "")
    }
        .sortedBy { it.focalLengthMm }
        .mapIndexed { idx, item ->
            val focalStr = if (item.focalLengthMm > 0f) {
                String.format(Locale.US, "%.1fmm", item.focalLengthMm)
            } else {
                "L${idx + 1}"
            }
            item.copy(label = "Lente ${idx + 1} ($focalStr)")
        }
}

@OptIn(ExperimentalCamera2Interop::class)
private fun buildCameraSelector(selectedCameraId: String?): CameraSelector {
    if (selectedCameraId == null) return CameraSelector.DEFAULT_BACK_CAMERA
    return CameraSelector.Builder()
        .addCameraFilter { infos ->
            infos.filter { Camera2CameraInfo.from(it).cameraId == selectedCameraId }
        }
        .build()
}

private suspend fun captureSingleToMediaStore(
    context: Context,
    imageCapture: ImageCapture
): Uri? = suspendCancellableCoroutine { cont ->
    val name = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())
    val values = createMediaStoreValues(name)
    val options = ImageCapture.OutputFileOptions.Builder(
        context.contentResolver,
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        values
    ).build()

    imageCapture.takePicture(
        options,
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                cont.resume(outputFileResults.savedUri)
            }

            override fun onError(exception: ImageCaptureException) {
                cont.resumeWithException(exception)
            }
        }
    )
}

private suspend fun captureToFile(
    context: Context,
    imageCapture: ImageCapture,
    file: File
) = suspendCancellableCoroutine<Unit> { cont ->
    val options = ImageCapture.OutputFileOptions.Builder(file).build()
    imageCapture.takePicture(
        options,
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                cont.resume(Unit)
            }

            override fun onError(exception: ImageCaptureException) {
                cont.resumeWithException(exception)
            }
        }
    )
}

private fun saveBitmapToMediaStore(context: Context, bitmap: Bitmap, name: String): Uri? {
    val values = createMediaStoreValues(name)
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: throw IllegalStateException("No se pudo crear el archivo en la galería")
    context.contentResolver.openOutputStream(uri)?.use { out ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
    }
    return uri
}

private fun createMediaStoreValues(name: String): ContentValues {
    return ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "IMG_PIX_$name")
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CameraPix")
        }
    }
}

private fun loadThumbnail(context: Context, uri: Uri): Bitmap? {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val maxDim = 256
                val w = info.size.width
                val h = info.size.height
                if (w > maxDim || h > maxDim) {
                    val scale = maxDim.toFloat() / maxOf(w, h)
                    decoder.setTargetSize((w * scale).roundToInt(), (h * scale).roundToInt())
                }
            }
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
    } catch (_: Exception) {
        null
    }
}
