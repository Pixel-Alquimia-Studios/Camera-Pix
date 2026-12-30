package com.mooncamera.app.camera

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.util.Range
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
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShutterSpeed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mooncamera.app.model.BokehStyle
import com.mooncamera.app.model.CameraMode
import com.mooncamera.app.model.CameraPreset
import com.mooncamera.app.model.GridType
import com.mooncamera.app.model.LongExpStyle
import com.mooncamera.app.model.PresetStorage
import com.mooncamera.app.model.TimerOption
import com.mooncamera.app.model.VideoFps
import com.mooncamera.app.model.kelvinToRggb
import com.mooncamera.app.BuildConfig
import com.mooncamera.app.ui.CameraInspectorDialog
import com.mooncamera.app.ui.MiniEditorDialog
import com.mooncamera.app.ui.UpdateAvailableDialog
import com.mooncamera.app.ui.components.FluentChip
import com.mooncamera.app.ui.components.FluentGlassPanel
import com.mooncamera.app.ui.components.ZoomDial
import com.mooncamera.app.ui.components.formatZoomLabel
import com.mooncamera.app.ui.components.performLightHaptic
import com.mooncamera.app.ui.components.performTickHaptic
import com.mooncamera.app.ui.theme.LocalFluentColors
import com.mooncamera.app.update.UpdateCheckResult
import com.mooncamera.app.update.UpdateChecker
import com.mooncamera.app.update.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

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

/** Tope a partir del cual no se aplica zoom digital extendido (el hardware ya reporta más). */
private const val EXTENDED_DIGITAL_ZOOM_THRESHOLD = 10.5f

/** Factor de zoom digital extendido cuando el hardware solo reporta ~10x (10x -> 60x). */
private const val EXTENDED_DIGITAL_ZOOM_FACTOR = 6f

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
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val captureExecutor = remember { Executors.newSingleThreadExecutor() }
    val telemetry = remember { LiveTelemetryState() }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
            captureExecutor.shutdown()
            telemetry.release()
        }
    }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    val recordingSecondsState = remember { mutableIntStateOf(0) }

    // Mode & Modular Carousel state
    var currentMode by remember { mutableStateOf(CameraMode.PHOTO) }
    var hiddenModes by remember { mutableStateOf(PresetStorage.loadHiddenModes(context)) }
    val visibleModes = remember(hiddenModes) {
        CameraMode.entries.filter { it !in hiddenModes }.ifEmpty { listOf(CameraMode.PHOTO) }
    }

    // Overlays & Tools
    var gridType by remember { mutableStateOf(GridType.THIRDS) }
    var showHorizonLevel by remember { mutableStateOf(true) }
    var showHistogram by remember { mutableStateOf(false) }
    var showZebras by remember { mutableStateOf(false) }
    var showPeaking by remember { mutableStateOf(false) }

    var showSettingsDialog by remember { mutableStateOf(false) }
    var showInspectorDialog by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var showMiniEditor by remember { mutableStateOf(false) }

    // Update check (GitHub Releases)
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateStatusMessage by remember { mutableStateOf<String?>(null) }
    var updateStatusIsError by remember { mutableStateOf(false) }

    // Presets
    var presets by remember { mutableStateOf(PresetStorage.loadPresets(context)) }

    // Available back lenses
    var backLenses by remember { mutableStateOf<List<BackLensOption>>(emptyList()) }
    var selectedCameraId by remember { mutableStateOf<String?>(null) }

    // Dynamic Zoom state read from CameraX ZoomState & Camera2 characteristics
    var minZoomRatio by remember { mutableFloatStateOf(1f) }
    var hardwareMaxZoom by remember { mutableFloatStateOf(1f) }
    var camera2MaxDigitalZoom by remember { mutableFloatStateOf(1f) }
    var camera2ZoomRatioMax by remember { mutableFloatStateOf(1f) }
    var desiredZoom by remember { mutableFloatStateOf(1f) }

    /**
     * Máximo real de zoom del dispositivo combinando CameraX (ZoomState) con Camera2
     * (SCALER_AVAILABLE_MAX_DIGITAL_ZOOM + CONTROL_ZOOM_RATIO_RANGE).
     * Si la cadena solo reporta ~10x, habilita zoom digital extendido "limpio" (escala de
     * preview + recorte en el burst) hasta 6x ese tope (ej. 10x -> 60x en el Xiaomi 15T).
     */
    fun computeMaxAllowedZoom(): Float {
        val base = max(hardwareMaxZoom, max(camera2MaxDigitalZoom, camera2ZoomRatioMax))
            .coerceAtLeast(minZoomRatio)
        return if (currentMode == CameraMode.VIDEO || base > EXTENDED_DIGITAL_ZOOM_THRESHOLD) {
            base
        } else {
            base * EXTENDED_DIGITAL_ZOOM_FACTOR
        }
    }

    val effectiveMaxZoom = computeMaxAllowedZoom()
    val digitalScale = if (desiredZoom > hardwareMaxZoom && hardwareMaxZoom > 0f && currentMode != CameraMode.VIDEO) {
        (desiredZoom / hardwareMaxZoom).coerceAtLeast(1f)
    } else {
        1f
    }

    val view = LocalView.current
    val fluent = LocalFluentColors.current

    // Camera2 manual capabilities
    var manualExposureSupported by remember { mutableStateOf(false) }
    var minExposureTimeNs by remember { mutableLongStateOf(1_000_000L) }
    var maxExposureTimeNs by remember { mutableLongStateOf(1_000_000_000L) }
    var minIso by remember { mutableIntStateOf(100) }
    var maxIso by remember { mutableIntStateOf(3200) }
    var minFocusDistance by remember { mutableFloatStateOf(10.0f) }

    // Pro / Moon manual parameters
    var shutterIndex by remember { mutableIntStateOf(2) }
    var manualIso by remember { mutableIntStateOf(100) }
    var wbKelvin by remember { mutableIntStateOf(0) }
    var manualFocusEnabled by remember { mutableStateOf(true) }
    var focusDistance by remember { mutableFloatStateOf(0.0f) }

    // Moon v2 special tools
    var timerOption by remember { mutableStateOf(TimerOption.TWO) }
    var gyroTriggerEnabled by remember { mutableStateOf(false) }
    var stackingEnabled by remember { mutableStateOf(true) }
    var antiHaloEnabled by remember { mutableStateOf(true) }
    var enhanceDetail by remember { mutableStateOf(true) }

    // Video Pro settings
    var videoUhd by remember { mutableStateOf(false) }
    var videoFps by remember { mutableStateOf(VideoFps.FPS_30) }
    var videoRule180 by remember { mutableStateOf(false) }
    var videoCineMask by remember { mutableStateOf(false) }
    var videoAeAfLocked by remember { mutableStateOf(false) }
    val audioVuLevel = rememberAudioVuLevel(enabled = currentMode == CameraMode.VIDEO)

    // Portrait settings
    var bokehStrength by remember { mutableFloatStateOf(0.65f) }
    var bokehStyle by remember { mutableStateOf(BokehStyle.CIRCULAR) }

    // Panorama state
    var panoHorizontal by remember { mutableStateOf(true) }
    val panoFrames = remember { mutableStateListOf<Bitmap>() }
    var panoGhostBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Long Exposure settings
    var longExpStyle by remember { mutableStateOf(LongExpStyle.SILKY_WATER) }

    // Scanner settings
    var scannerExportPdf by remember { mutableStateOf(true) }

    // Fallback EV compensation
    var exposureSupported by remember { mutableStateOf(false) }
    var minExposureIndex by remember { mutableIntStateOf(0) }
    var maxExposureIndex by remember { mutableIntStateOf(0) }
    var exposureStepEv by remember { mutableFloatStateOf(0.5f) }
    var currentExposureIndex by remember { mutableIntStateOf(0) }
    var showEvBar by remember { mutableStateOf(false) }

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
        val clamped = targetZoom.coerceIn(minZoomRatio, computeMaxAllowedZoom())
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

        if (currentMode == CameraMode.VIDEO) {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                Range(videoFps.fps, videoFps.fps)
            )
            if (videoRule180 && manualExposureSupported) {
                val shutterNs = (1_000_000_000L / (videoFps.fps * 2)).coerceIn(minExposureTimeNs, maxExposureTimeNs)
                builder
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                    .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, shutterNs)
                    .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, manualIso.coerceIn(minIso, maxIso))
            } else {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, videoAeAfLocked)
            }
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                if (videoAeAfLocked) CameraMetadata.CONTROL_AF_MODE_AUTO else CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            )
        } else {
            if (isManualMode && manualExposureSupported) {
                val shutterNs = SHUTTER_PRESETS_NS[shutterIndex].first
                    .coerceIn(minExposureTimeNs, maxExposureTimeNs)
                val iso = manualIso.coerceIn(minIso, maxIso)
                builder
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
                    .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, shutterNs)
                    .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            } else {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
            }

            if (isManualMode && wbKelvin > 0) {
                builder
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_OFF)
                    .setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_MODE, CameraMetadata.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
                    .setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_GAINS, kelvinToRggb(wbKelvin))
            } else {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
            }

            if (isManualMode && manualFocusEnabled) {
                builder
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                    .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDistance.coerceIn(0f, minFocusDistance))
            } else {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            }
        }

        cam2Control.setCaptureRequestOptions(builder.build())
    }

    // Bind CameraX (rebinds when mode switches into/out of VIDEO, or lens/quality changes)
    val isVideoMode = currentMode == CameraMode.VIDEO
    LaunchedEffect(lifecycleOwner, selectedCameraId, isVideoMode, videoUhd) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            if (backLenses.isEmpty()) {
                backLenses = discoverBackLenses(cameraProvider.availableCameraInfos)
            }

            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val cameraSelector = buildCameraSelector(selectedCameraId)

            try {
                cameraProvider.unbindAll()
                val boundCamera = if (isVideoMode) {
                    val qualitySelector = QualitySelector.from(
                        if (videoUhd) Quality.UHD else Quality.FHD
                    )
                    val recorder = Recorder.Builder()
                        .setQualitySelector(qualitySelector)
                        .build()
                    val vCapture = VideoCapture.withOutput(recorder)
                    videoCapture = vCapture
                    imageCapture = null
                    cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, vCapture)
                } else {
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .build()
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .apply {
                            setAnalyzer(
                                analysisExecutor,
                                LiveTelemetryAnalyzer(
                                    computeHistogram = { showHistogram },
                                    computeZebras = { showZebras },
                                    computePeaking = { showPeaking },
                                    computeRadar = { desiredZoom >= 15f && currentMode != CameraMode.VIDEO },
                                    onTelemetry = { telemetry.publish(it) }
                                )
                            )
                        }
                    imageCapture = capture
                    videoCapture = null
                    cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, capture, analysis)
                }

                camera = boundCamera

                val caps = readCamera2Capabilities(boundCamera)
                manualExposureSupported = caps.manualExposure
                caps.exposureRange?.let {
                    minExposureTimeNs = it.lower
                    maxExposureTimeNs = it.upper
                }
                caps.isoRange?.let {
                    minIso = it.lower
                    maxIso = it.upper
                    manualIso = manualIso.coerceIn(minIso, maxIso)
                }
                minFocusDistance = caps.minFocusDistance
                camera2MaxDigitalZoom = caps.maxDigitalZoom.coerceAtLeast(1f)
                camera2ZoomRatioMax = caps.zoomRatioRange?.upper?.coerceAtLeast(1f) ?: 1f
                desiredZoom = desiredZoom.coerceIn(minZoomRatio, computeMaxAllowedZoom())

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
        currentMode, shutterIndex, manualIso, wbKelvin, manualFocusEnabled, focusDistance,
        videoFps, videoRule180, videoAeAfLocked, camera
    ) {
        applyCamera2Settings(camera)
    }

    // Recording elapsed timer
    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSecondsState.intValue = 0
            while (isRecording) {
                delay(1000)
                recordingSecondsState.intValue++
            }
        }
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
                val maxAllowed = computeMaxAllowedZoom()
                if (desiredZoom !in state.minZoomRatio..maxAllowed) {
                    desiredZoom = desiredZoom.coerceIn(state.minZoomRatio, maxAllowed)
                }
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

    fun toggleVideoRecording() {
        val vCapture = videoCapture ?: return
        val existing = activeRecording
        if (existing != null) {
            existing.stop()
            activeRecording = null
            isRecording = false
            return
        }

        val name = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "VID_PIX_$name")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/CameraPix")
            }
        }
        val outputOptions = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(contentValues).build()

        val pending = vCapture.output.prepareRecording(context, outputOptions).apply {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                withAudioEnabled()
            }
        }

        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> isRecording = true
                is VideoRecordEvent.Finalize -> {
                    isRecording = false
                    activeRecording = null
                    if (event.hasError()) {
                        Toast.makeText(context, "Error video: ${event.cause?.message}", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(context, "Video guardado en Movies/CameraPix", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    fun finishPanoramaStitch() {
        if (panoFrames.size < 2 || isCapturing) return
        isCapturing = true
        val framesCopy = panoFrames.toList()
        panoFrames.clear()
        panoGhostBitmap = null

        coroutineScope.launch {
            captureStatusText = "Uniendo panorámica..."
            try {
                val uri = withContext(Dispatchers.IO) {
                    val stitched = BurstProcessor.stitchPanorama(framesCopy, panoHorizontal)
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())
                    val saved = saveBitmapToMediaStore(context, stitched, "PANO_$stamp")
                    stitched.recycle()
                    saved
                }
                lastPhotoUri = uri
                Toast.makeText(context, "Panorámica guardada", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al unir: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                captureStatusText = null
                isCapturing = false
            }
        }
    }

    fun triggerCapture() {
        if (currentMode == CameraMode.VIDEO) {
            toggleVideoRecording()
            return
        }
        val capture = imageCapture ?: return
        if (isCapturing) return
        isCapturing = true

        coroutineScope.launch {
            try {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())

                when (currentMode) {
                    CameraMode.PANORAMA -> {
                        showShutterFlash = true
                        delay(80)
                        showShutterFlash = false
                        val temp = File(context.cacheDir, "pano_${stamp}_${panoFrames.size}.jpg")
                        captureToFile(capture, temp, captureExecutor)
                        val bmp = withContext(Dispatchers.IO) {
                            BurstProcessor.decodeOrientedAndCropped(temp, 1f).also { temp.delete() }
                        }
                        panoFrames.add(bmp)
                        panoGhostBitmap = bmp
                        Toast.makeText(context, "Toma ${panoFrames.size} lista. Desliza y dispara otra o pulsa ✓", Toast.LENGTH_SHORT).show()
                    }

                    CameraMode.LONG_EXP -> {
                        val total = 10
                        val files = mutableListOf<File>()
                        for (i in 0 until total) {
                            captureStatusText = "${longExpStyle.label}: ${i + 1}/$total"
                            if (i == 0) {
                                showShutterFlash = true
                                delay(80)
                                showShutterFlash = false
                            }
                            val temp = File(context.cacheDir, "lexp_${stamp}_$i.jpg")
                            captureToFile(capture, temp, captureExecutor)
                            files.add(temp)
                        }
                        captureStatusText = "Fusionando fotogramas..."
                        val uri = withContext(Dispatchers.IO) {
                            val bmps = files.map { f -> BurstProcessor.decodeOrientedAndCropped(f, digitalScale).also { f.delete() } }
                            val result = BurstProcessor.accumulateLongExposure(bmps, longExpStyle)
                            val saved = saveBitmapToMediaStore(context, result, "LEXP_$stamp")
                            result.recycle()
                            saved
                        }
                        lastPhotoUri = uri
                        Toast.makeText(context, "Larga Exposición guardada", Toast.LENGTH_SHORT).show()
                    }

                    CameraMode.PORTRAIT -> {
                        showShutterFlash = true
                        delay(90)
                        showShutterFlash = false
                        captureStatusText = "Aplicando Bokeh..."
                        val temp = File(context.cacheDir, "port_$stamp.jpg")
                        captureToFile(capture, temp, captureExecutor)
                        val uri = withContext(Dispatchers.IO) {
                            val src = BurstProcessor.decodeOrientedAndCropped(temp, digitalScale).also { temp.delete() }
                            val out = BurstProcessor.applyPortraitBokeh(src, bokehStrength, bokehStyle)
                            if (out != src) src.recycle()
                            val saved = saveBitmapToMediaStore(context, out, "PORT_$stamp")
                            out.recycle()
                            saved
                        }
                        lastPhotoUri = uri
                        Toast.makeText(context, "Retrato guardado", Toast.LENGTH_SHORT).show()
                    }

                    CameraMode.SCANNER -> {
                        showShutterFlash = true
                        delay(90)
                        showShutterFlash = false
                        captureStatusText = "Mejorando documento..."
                        val temp = File(context.cacheDir, "scan_$stamp.jpg")
                        captureToFile(capture, temp, captureExecutor)
                        val savedUri = withContext(Dispatchers.IO) {
                            val src = BurstProcessor.decodeOrientedAndCropped(temp, 1f).also { temp.delete() }
                            val doc = BurstProcessor.enhanceDocument(src)
                            if (doc != src) src.recycle()
                            val imgUri = saveBitmapToMediaStore(context, doc, "DOC_$stamp")
                            if (scannerExportPdf) {
                                DocumentPdfExporter.saveBitmapAsPdf(context, doc, stamp)
                            }
                            doc.recycle()
                            imgUri
                        }
                        lastPhotoUri = savedUri
                        val msg = if (scannerExportPdf) "Documento guardado (Imagen + PDF)" else "Documento guardado"
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }

                    else -> {
                        // PHOTO, PRO, MOON
                        val timerSec = if (currentMode == CameraMode.MOON) timerOption.seconds else 0
                        if (timerSec > 0) {
                            for (s in timerSec downTo 1) {
                                countdownSeconds = s
                                delay(1000)
                            }
                            countdownSeconds = 0
                        }

                        if (currentMode == CameraMode.MOON && gyroTriggerEnabled) {
                            captureStatusText = "Esperando quietud..."
                            val deadline = System.currentTimeMillis() + 2500L
                            while (!motionState.isSteady && System.currentTimeMillis() < deadline) {
                                delay(60)
                            }
                        }

                        val useStack = currentMode == CameraMode.MOON && stackingEnabled
                        val frameCount = if (useStack) 5 else 1

                        if (frameCount == 1 && digitalScale <= 1.01f && currentMode != CameraMode.MOON) {
                            showShutterFlash = true
                            delay(90)
                            showShutterFlash = false
                            lastPhotoUri = captureSingleToMediaStore(context, capture)
                            Toast.makeText(context, "Foto guardada en Galería", Toast.LENGTH_SHORT).show()
                        } else {
                            val tempFiles = mutableListOf<File>()
                            for (i in 0 until frameCount) {
                                captureStatusText = if (frameCount > 1) "Apilando ${i + 1}/$frameCount..." else "Procesando..."
                                if (i == 0) {
                                    showShutterFlash = true
                                    delay(90)
                                    showShutterFlash = false
                                }
                                val temp = File(context.cacheDir, "pix_${stamp}_$i.jpg")
                                captureToFile(capture, temp, captureExecutor)
                                tempFiles.add(temp)
                            }
                            captureStatusText = if (frameCount > 1) "Alineando cráteres..." else "Guardando..."
                            val savedUri = withContext(Dispatchers.IO) {
                                val bitmaps = tempFiles.map { f ->
                                    BurstProcessor.decodeOrientedAndCropped(f, digitalScale).also { f.delete() }
                                }
                                var result = if (bitmaps.size > 1) BurstProcessor.stackFrames(bitmaps) else bitmaps.first()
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
                    }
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

    LaunchedEffect(volumeShutterFlow) {
        volumeShutterFlow.collect { triggerCapture() }
    }

    fun switchMode(mode: CameraMode) {
        if (isRecording) return
        currentMode = mode
        if (mode != CameraMode.PANORAMA) {
            panoFrames.forEach { if (!it.isRecycled) it.recycle() }
            panoFrames.clear()
            panoGhostBitmap = null
        }
        when (mode) {
            CameraMode.MOON -> {
                gridType = GridType.CROSSHAIR
                manualFocusEnabled = true
                focusDistance = 0.0f
                shutterIndex = 2
                manualIso = 100.coerceIn(minIso, maxIso)
            }
            CameraMode.PRO -> manualFocusEnabled = false
            CameraMode.VIDEO -> {
                desiredZoom = desiredZoom.coerceAtMost(hardwareMaxZoom)
                gridType = GridType.THIRDS
            }
            else -> {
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
        // Camera Preview
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
        ) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(scaleX = digitalScale, scaleY = digitalScale)
            )
        }

        // Panorama Ghost Overlay
        if (currentMode == CameraMode.PANORAMA && panoGhostBitmap != null) {
            val ghost = panoGhostBitmap!!
            Image(
                bitmap = ghost.asImageBitmap(),
                contentDescription = "Ghost Pano",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(if (panoHorizontal) Alignment.CenterStart else Alignment.TopCenter)
                    .then(
                        if (panoHorizontal) Modifier.width(80.dp).fillMaxHeight()
                        else Modifier.height(80.dp).fillMaxWidth()
                    )
                    .alpha(0.35f)
            )
        }

        // Zebras & Focus Peaking Live Overlays (aislados: los ticks de telemetría no recomponen la pantalla)
        if ((showZebras || showPeaking) && currentMode != CameraMode.VIDEO) {
            ZebrasPeakingOverlay(showZebras, showPeaking, telemetry)
        }

        // Cine 21:9 letterbox mask in Video mode
        if (currentMode == CameraMode.VIDEO && videoCineMask) {
            Box(modifier = Modifier.fillMaxWidth().height(92.dp).background(Color.Black).align(Alignment.TopCenter))
            Box(modifier = Modifier.fillMaxWidth().height(92.dp).background(Color.Black).align(Alignment.BottomCenter))
        }

        // Scanner frame guide
        if (currentMode == CameraMode.SCANNER) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.84f)
                    .fillMaxHeight(0.56f)
                    .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
            )
        }

        // Grids & Reticles
        if (gridType != GridType.NONE) {
            val accentColor = MaterialTheme.colorScheme.primary
            Canvas(modifier = Modifier.fillMaxSize()) {
                when (gridType) {
                    GridType.THIRDS -> {
                        val lineColor = Color.White.copy(alpha = 0.32f)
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

        // Horizon Level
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

        // Live Histogram (top-left below bar, aislado del resto de la pantalla)
        if (showHistogram && currentMode != CameraMode.VIDEO) {
            HistogramPanel(
                telemetry,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 112.dp, start = 12.dp)
            )
        }

        // PiP Radar de Encuadre when zoom >= 15x (aislado de la telemetría)
        if (desiredZoom >= 15f && currentMode != CameraMode.VIDEO) {
            RadarPiPPanel(
                telemetry = telemetry,
                zoomLabel = formatZoomLabel(desiredZoom),
                digitalScale = digitalScale,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 112.dp, end = 12.dp)
            )
        }

        // Audio VU Meter in Video Mode (aislado: el nivel de audio no recomponen la pantalla completa)
        if (currentMode == CameraMode.VIDEO) {
            VideoVuMeterPanel(
                audioLevel = audioVuLevel,
                isRecording = isRecording,
                recordingSeconds = recordingSecondsState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 112.dp)
            )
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

        if (countdownSeconds > 0) {
            Text(
                text = "$countdownSeconds",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 72.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        captureStatusText?.let { status ->
            FluentGlassPanel(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = 150.dp),
                shape = RoundedCornerShape(20.dp),
                highOpacity = true
            ) {
                Text(
                    text = status,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = showShutterFlash,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f)))
        }

        // FLOATING FLUENT TOP BAR
        FluentGlassPanel(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            shape = RoundedCornerShape(22.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(fluent.chipInactive)
                            .border(0.8.dp, fluent.borderSubtle, RoundedCornerShape(16.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        val maxLbl = if (currentMode == CameraMode.VIDEO) hardwareMaxZoom else effectiveMaxZoom
                        Text(
                            text = "${formatZoomLabel(desiredZoom)} / ${formatZoomLabel(maxLbl)}",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (currentMode == CameraMode.MOON) {
                            SmallToggleChip(timerOption.label, timerOption != TimerOption.OFF, Icons.Default.Timer) {
                                timerOption = TimerOption.entries[(TimerOption.entries.indexOf(timerOption) + 1) % TimerOption.entries.size]
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            SmallToggleChip("Quieto", gyroTriggerEnabled, Icons.Default.Vibration) {
                                gyroTriggerEnabled = !gyroTriggerEnabled
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            SmallToggleChip("5x", stackingEnabled, Icons.Default.Layers) {
                                stackingEnabled = !stackingEnabled
                            }
                        }

                        if (isManualMode) {
                            Spacer(modifier = Modifier.width(4.dp))
                            FluentChip(
                                text = if (manualFocusEnabled) "MF ∞" else "AF",
                                active = manualFocusEnabled,
                                onClick = {
                                    manualFocusEnabled = !manualFocusEnabled
                                    if (manualFocusEnabled) focusDistance = 0.0f
                                }
                            )
                        }

                        if (currentMode != CameraMode.VIDEO) {
                            IconButton(
                                onClick = {
                                    performLightHaptic(view)
                                    showHistogram = !showHistogram
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.BarChart,
                                    contentDescription = "Histograma",
                                    tint = if (showHistogram) MaterialTheme.colorScheme.primary else fluent.contentSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                performLightHaptic(view)
                                gridType = GridType.entries[(GridType.entries.indexOf(gridType) + 1) % GridType.entries.size]
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Default.GridOn,
                                contentDescription = "Cuadrícula",
                                tint = if (gridType != GridType.NONE) MaterialTheme.colorScheme.primary else fluent.contentSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                performLightHaptic(view)
                                showSettingsDialog = true
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "Ajustes", tint = fluent.contentPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Secondary mode-specific chips
                if (currentMode == CameraMode.MOON || currentMode == CameraMode.PRO) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (currentMode == CameraMode.MOON) {
                            SmallToggleChip("Anti-Halo", antiHaloEnabled, Icons.Default.CenterFocusStrong) { antiHaloEnabled = !antiHaloEnabled }
                            Spacer(modifier = Modifier.width(6.dp))
                            SmallToggleChip("Cráter+", enhanceDetail, Icons.Default.AutoFixHigh) { enhanceDetail = !enhanceDetail }
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        SmallToggleChip("Cebras", showZebras, Icons.Default.Brightness6) { showZebras = !showZebras }
                        Spacer(modifier = Modifier.width(6.dp))
                        SmallToggleChip("Peaking", showPeaking, Icons.Default.CenterFocusStrong) { showPeaking = !showPeaking }
                        Spacer(modifier = Modifier.width(6.dp))
                        SmallToggleChip("Roja", nightVision, Icons.Default.NightsStay, onToggleNightVision)
                    }
                } else if (currentMode == CameraMode.VIDEO) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        SmallToggleChip(if (videoUhd) "4K" else "1080p", videoUhd, Icons.Default.Settings) { if (!isRecording) videoUhd = !videoUhd }
                        Spacer(modifier = Modifier.width(5.dp))
                        SmallToggleChip(videoFps.label, true, Icons.Default.ShutterSpeed) {
                            videoFps = VideoFps.entries[(VideoFps.entries.indexOf(videoFps) + 1) % VideoFps.entries.size]
                        }
                        Spacer(modifier = Modifier.width(5.dp))
                        SmallToggleChip("180°", videoRule180, Icons.Default.ShutterSpeed) { videoRule180 = !videoRule180 }
                        Spacer(modifier = Modifier.width(5.dp))
                        SmallToggleChip("21:9", videoCineMask, Icons.Default.GridOn) { videoCineMask = !videoCineMask }
                        Spacer(modifier = Modifier.width(5.dp))
                        SmallToggleChip("Lock", videoAeAfLocked, Icons.Default.Lock) { videoAeAfLocked = !videoAeAfLocked }
                    }
                }

                if (backLenses.size > 1) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        backLenses.forEachIndexed { index, lens ->
                            val isSelected = selectedCameraId == lens.cameraId || (selectedCameraId == null && index == 0)
                            FluentChip(
                                text = lens.label,
                                active = isSelected,
                                modifier = Modifier.padding(horizontal = 3.dp),
                                onClick = {
                                    selectedCameraId = lens.cameraId
                                    desiredZoom = 1f.coerceIn(minZoomRatio, effectiveMaxZoom)
                                }
                            )
                        }
                    }
                }
            }
        }

        // FLOATING FLUENT BOTTOM CONTROLS DECK
        FluentGlassPanel(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            shape = RoundedCornerShape(24.dp),
            highOpacity = true
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            // Mode-specific controls
            when (currentMode) {
                CameraMode.PRO -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) { Text(preset.name, color = Color.White, fontSize = 11.sp) }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                                .clickable { showSavePresetDialog = true }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.BookmarkAdd, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Guardar", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                CameraMode.PORTRAIT -> {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        SmallToggleChip(bokehStyle.label, true, Icons.Default.CenterFocusStrong) {
                            bokehStyle = if (bokehStyle == BokehStyle.CIRCULAR) BokehStyle.ANAMORPHIC else BokehStyle.CIRCULAR
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Bokeh ${(bokehStrength * 100).roundToInt()}%", color = Color.White, fontSize = 11.sp, modifier = Modifier.width(68.dp))
                        Slider(
                            value = bokehStrength,
                            onValueChange = { bokehStrength = it },
                            valueRange = 0.2f..1.0f,
                            modifier = Modifier.weight(1f).height(28.dp),
                            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary)
                        )
                    }
                }

                CameraMode.PANORAMA -> {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        SmallToggleChip(if (panoHorizontal) "Horizontal →" else "Vertical ↑", true, Icons.Default.GridOn) {
                            if (panoFrames.isEmpty()) panoHorizontal = !panoHorizontal
                        }
                        if (panoFrames.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Tomas: ${panoFrames.size}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            if (panoFrames.size >= 2) {
                                Spacer(modifier = Modifier.width(10.dp))
                                SmallToggleChip("Unir Pano", true, Icons.Default.Check) { finishPanoramaStitch() }
                            }
                        }
                    }
                }

                CameraMode.LONG_EXP -> {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        LongExpStyle.entries.forEach { st ->
                            SmallToggleChip(st.label, longExpStyle == st, Icons.Default.Layers) { longExpStyle = st }
                        }
                    }
                }

                CameraMode.SCANNER -> {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        SmallToggleChip(if (scannerExportPdf) "Guardar JPG + PDF" else "Solo JPG", scannerExportPdf, Icons.Default.Check) {
                            scannerExportPdf = !scannerExportPdf
                        }
                    }
                }

                else -> Unit
            }

            // Manual Shutter & ISO (Moon + Pro)
            if (isManualMode && manualExposureSupported) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ShutterSpeed, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(SHUTTER_PRESETS_NS[shutterIndex].second, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(52.dp))
                    Slider(
                        value = shutterIndex.toFloat(),
                        onValueChange = { shutterIndex = it.roundToInt().coerceIn(0, SHUTTER_PRESETS_NS.lastIndex) },
                        valueRange = 0f..SHUTTER_PRESETS_NS.lastIndex.toFloat(),
                        steps = SHUTTER_PRESETS_NS.size - 2,
                        modifier = Modifier.weight(1f).height(28.dp),
                        colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Brightness6, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("ISO $manualIso", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(52.dp))
                    val maxSliderIso = maxIso.coerceAtMost(3200).coerceAtLeast(minIso + 50)
                    Slider(
                        value = manualIso.toFloat(),
                        onValueChange = { manualIso = ((it / 50f).roundToInt() * 50).coerceIn(minIso, maxSliderIso) },
                        valueRange = minIso.toFloat()..maxSliderIso.toFloat(),
                        modifier = Modifier.weight(1f).height(28.dp),
                        colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary)
                    )
                }

                if (currentMode == CameraMode.PRO) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.WbSunny, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (wbKelvin == 0) "AWB" else "${wbKelvin}K", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(52.dp))
                        Slider(
                            value = if (wbKelvin == 0) 2400f else wbKelvin.toFloat(),
                            onValueChange = { v -> wbKelvin = if (v < 2500f) 0 else ((v / 100f).roundToInt() * 100).coerceIn(2500, 7500) },
                            valueRange = 2400f..7500f,
                            modifier = Modifier.weight(1f).height(28.dp),
                            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.secondary, activeTrackColor = MaterialTheme.colorScheme.secondary)
                        )
                    }
                }
            } else if (currentMode == CameraMode.PHOTO && exposureSupported && maxExposureIndex > minExposureIndex) {
                val evValue = currentExposureIndex * exposureStepEv
                // Toggle compacto de EV: oculto por defecto, muestra el valor junto al sol si es != 0.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallToggleChip(
                        text = if (evValue != 0f) String.format(Locale.US, "EV %+.1f", evValue) else "EV",
                        active = showEvBar,
                        icon = Icons.Default.WbSunny
                    ) { showEvBar = !showEvBar }
                }
                AnimatedVisibility(
                    visible = showEvBar,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Brightness6, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(String.format(Locale.US, "%+.1f EV", evValue), color = Color.White, fontSize = 11.sp, modifier = Modifier.width(52.dp))
                        Slider(
                            value = currentExposureIndex.toFloat(),
                            onValueChange = { value ->
                                val idx = value.roundToInt().coerceIn(minExposureIndex, maxExposureIndex)
                                currentExposureIndex = idx
                                camera?.cameraControl?.setExposureCompensationIndex(idx)
                            },
                            valueRange = minExposureIndex.toFloat()..maxExposureIndex.toFloat(),
                            modifier = Modifier.weight(1f).height(28.dp),
                            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }

            if (isManualMode && manualFocusEnabled) {
                val maxFineFocus = minFocusDistance.coerceAtMost(1.0f)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(String.format(Locale.US, "Foco %.2f", focusDistance), color = MaterialTheme.colorScheme.secondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(58.dp))
                    Slider(
                        value = focusDistance.coerceIn(0f, maxFineFocus),
                        onValueChange = { focusDistance = it },
                        valueRange = 0f..maxFineFocus,
                        modifier = Modifier.weight(1f).height(28.dp),
                        colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.secondary, activeTrackColor = MaterialTheme.colorScheme.secondary)
                    )
                }
            }

            // Dynamic Fluent ZoomDial (hidden in Panorama for clean stitching)
            if (currentMode != CameraMode.PANORAMA) {
                Spacer(modifier = Modifier.height(4.dp))
                ZoomDial(
                    currentZoom = desiredZoom,
                    minZoom = minZoomRatio,
                    maxZoom = if (currentMode == CameraMode.VIDEO) hardwareMaxZoom else effectiveMaxZoom,
                    onZoomChange = { applyZoom(it) },
                    accentColor = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
            }

            // Modular Mode Carousel (Scrollable with smooth animated indicator & haptics)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                visibleModes.forEach { mode ->
                    val selected = mode == currentMode
                    val modeBg by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent,
                        animationSpec = tween(160),
                        label = "modeBg"
                    )
                    val modeText by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary else fluent.contentSecondary,
                        animationSpec = tween(160),
                        label = "modeText"
                    )
                    val modeBorder by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else Color.Transparent,
                        animationSpec = tween(160),
                        label = "modeBorder"
                    )
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(modeBg)
                            .border(0.8.dp, modeBorder, RoundedCornerShape(16.dp))
                            .clickable(interactionSource = interaction, indication = null) {
                                if (!selected) {
                                    performTickHaptic(view)
                                    switchMode(mode)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = mode.label,
                            color = modeText,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Capture Row: Thumbnail | Shutter / Record | Mini-Editor
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(fluent.chipInactive)
                        .border(0.8.dp, fluent.borderSubtle, RoundedCornerShape(14.dp))
                        .clickable(enabled = lastPhotoUri != null) {
                            performLightHaptic(view)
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
                        Image(bmp.asImageBitmap(), contentDescription = "Última foto", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = "Galería", tint = fluent.contentSecondary, modifier = Modifier.size(22.dp))
                    }
                }

                // Shutter / Video Record Button with Fluent spring press feedback
                val shutterInteraction = remember { MutableInteractionSource() }
                val shutterPressed by shutterInteraction.collectIsPressedAsState()
                val shutterScale by animateFloatAsState(
                    targetValue = if (shutterPressed) 0.90f else 1f,
                    animationSpec = spring(stiffness = 700f),
                    label = "shutterScale"
                )
                val shutterAlpha by animateFloatAsState(if (isCapturing) 0.5f else 1f, label = "shutter")
                val innerColor by animateColorAsState(
                    targetValue = when {
                        currentMode == CameraMode.VIDEO -> Color.Red
                        isManualMode -> MaterialTheme.colorScheme.primary
                        else -> fluent.contentPrimary
                    },
                    animationSpec = tween(200),
                    label = "shutterInner"
                )
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .graphicsLayer(scaleX = shutterScale, scaleY = shutterScale)
                        .alpha(shutterAlpha)
                        .clip(CircleShape)
                        .border(3.dp, fluent.contentPrimary.copy(alpha = 0.92f), CircleShape)
                        .padding(6.dp)
                        .clip(if (isRecording) RoundedCornerShape(10.dp) else CircleShape)
                        .background(innerColor)
                        .clickable(
                            interactionSource = shutterInteraction,
                            indication = null,
                            enabled = !isCapturing
                        ) {
                            performLightHaptic(view)
                            triggerCapture()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 3.dp)
                    }
                }

                // Mini-Editor Button
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (lastPhotoUri != null) fluent.chipInactive else Color.Transparent)
                        .border(
                            0.8.dp,
                            if (lastPhotoUri != null) fluent.borderSubtle else Color.Transparent,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable(enabled = lastPhotoUri != null) {
                            performLightHaptic(view)
                            showMiniEditor = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (lastPhotoUri != null) {
                        Icon(Icons.Default.Tune, contentDescription = "Mini-Editor", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
        }
    }

    if (showSettingsDialog) {
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            title = { Text("Ajustes de Camera Pix v${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onToggleNightVision() }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = nightVision, onCheckedChange = { onToggleNightVision() })
                        Text("Modo Visión Nocturna (UI Roja)")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { showHorizonLevel = !showHorizonLevel }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = showHorizonLevel, onCheckedChange = { showHorizonLevel = it })
                        Text("Nivel de horizonte artificial")
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Modos visibles en carrusel:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    CameraMode.entries.forEach { mode ->
                        val isVisible = mode !in hiddenModes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val next = hiddenModes.toMutableSet()
                                    if (isVisible && visibleModes.size > 1) next.add(mode) else next.remove(mode)
                                    hiddenModes = next
                                    PresetStorage.saveHiddenModes(context, next)
                                    if (currentMode in next) switchMode(CameraMode.entries.first { it !in next })
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = isVisible, onCheckedChange = null)
                            Text(mode.label, fontSize = 13.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = { showSettingsDialog = false; showInspectorDialog = true }) {
                        Text("Abrir Camera2 Inspector (Hardware)")
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Camera Pix v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                    TextButton(
                        enabled = !isCheckingUpdate,
                        onClick = {
                            if (!isCheckingUpdate) {
                                updateStatusMessage = null
                                updateStatusIsError = false
                                isCheckingUpdate = true
                                coroutineScope.launch {
                                    when (val result = UpdateChecker.checkForUpdate()) {
                                        is UpdateCheckResult.UpdateAvailable -> {
                                            updateInfo = result.info
                                        }
                                        UpdateCheckResult.UpToDate -> {
                                            updateStatusMessage = "Ya tienes la última versión instalada ✔"
                                        }
                                        is UpdateCheckResult.Error -> {
                                            // Mostrar el fallo real (red, HTTP, permisos…) en la UI
                                            updateStatusMessage = result.message
                                            updateStatusIsError = true
                                        }
                                    }
                                    isCheckingUpdate = false
                                }
                            }
                        }
                    ) {
                        Text(if (isCheckingUpdate) "Buscando…" else "Buscar actualizaciones")
                    }
                    updateStatusMessage?.let { message ->
                        Text(
                            text = message,
                            fontSize = 12.sp,
                            color = if (updateStatusIsError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSettingsDialog = false }) { Text("Listo") } }
        )
    }

    if (showSavePresetDialog) {
        var presetName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = { Text("Guardar Preset Pro") },
            text = {
                OutlinedTextField(value = presetName, onValueChange = { presetName = it }, label = { Text("Nombre") }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = presetName.trim()
                    if (trimmed.isNotEmpty()) {
                        val updated = presets + CameraPreset(trimmed, shutterIndex, manualIso, wbKelvin, manualFocusEnabled, focusDistance)
                        presets = updated
                        PresetStorage.savePresets(context, updated)
                        Toast.makeText(context, "Preset guardado", Toast.LENGTH_SHORT).show()
                    }
                    showSavePresetDialog = false
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { showSavePresetDialog = false }) { Text("Cancelar") } }
        )
    }

    if (showInspectorDialog) {
        CameraInspectorDialog(onDismiss = { showInspectorDialog = false })
    }

    if (showMiniEditor && lastPhotoUri != null) {
        MiniEditorDialog(
            photoUri = lastPhotoUri!!,
            onDismiss = { showMiniEditor = false },
            onSaved = { newUri ->
                lastPhotoUri = newUri
                showMiniEditor = false
            }
        )
    }

    updateInfo?.let { info ->
        UpdateAvailableDialog(info = info, onDismiss = { updateInfo = null })
    }
}

@Composable
private fun SmallToggleChip(
    text: String,
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    FluentChip(text = text, active = active, icon = icon, onClick = onClick)
}

/**
 * Zebras & peaking aislados en su propio composable: los updates de [LiveTelemetryState]
 * solo recomponen este Canvas y no la [CameraScreen] completa.
 */
@Composable
private fun ZebrasPeakingOverlay(
    showZebras: Boolean,
    showPeaking: Boolean,
    telemetry: LiveTelemetryState
) {
    if (!showZebras && !showPeaking) return
    Canvas(modifier = Modifier.fillMaxSize()) {
        if (showZebras) {
            telemetry.zebraPoints.forEach { pt ->
                val px = pt.x * size.width
                val py = pt.y * size.height
                drawLine(
                    color = Color(0xFFFF5252).copy(alpha = 0.85f),
                    start = Offset(px - 4f, py - 4f),
                    end = Offset(px + 4f, py + 4f),
                    strokeWidth = 2f
                )
            }
        }
        if (showPeaking) {
            telemetry.peakingPoints.forEach { pt ->
                drawCircle(
                    color = Color(0xFF00E5FF).copy(alpha = 0.8f),
                    radius = 2.5f,
                    center = Offset(pt.x * size.width, pt.y * size.height)
                )
            }
        }
    }
}

@Composable
private fun HistogramPanel(telemetry: LiveTelemetryState, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    FluentGlassPanel(
        modifier = modifier.size(width = 114.dp, height = 50.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp)
        ) {
            val bins = telemetry.histogram
            val barW = size.width / bins.size
            bins.forEachIndexed { idx, v ->
                val bh = size.height * v.coerceIn(0f, 1f)
                drawRect(
                    color = primary.copy(alpha = 0.88f),
                    topLeft = Offset(idx * barW, size.height - bh),
                    size = Size((barW - 1f).coerceAtLeast(1f), bh)
                )
            }
        }
    }
}

@Composable
private fun RadarPiPPanel(
    telemetry: LiveTelemetryState,
    zoomLabel: String,
    digitalScale: Float,
    modifier: Modifier = Modifier
) {
    val fluent = LocalFluentColors.current
    val primary = MaterialTheme.colorScheme.primary
    FluentGlassPanel(
        modifier = modifier.size(width = 90.dp, height = 114.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            telemetry.radarThumbnail?.let { radarBmp ->
                Image(
                    bitmap = radarBmp.asImageBitmap(),
                    contentDescription = "Radar en vivo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            val boxFraction = (1f / digitalScale).coerceIn(0.16f, 0.88f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val rw = size.width * boxFraction
                val rh = size.height * boxFraction
                drawRect(
                    color = primary,
                    topLeft = Offset((size.width - rw) / 2f, (size.height - rh) / 2f),
                    size = Size(rw, rh),
                    style = Stroke(2.dp.toPx())
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(fluent.panelBottomStrong)
                    .padding(vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "RADAR $zoomLabel",
                    color = primary,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun VideoVuMeterPanel(
    audioLevel: State<Float>,
    isRecording: Boolean,
    recordingSeconds: State<Int>,
    modifier: Modifier = Modifier
) {
    FluentGlassPanel(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isRecording) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color.Red))
                Spacer(modifier = Modifier.width(6.dp))
                val seconds = recordingSeconds.value
                Text(
                    text = String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(10.dp))
            }
            Text("VU", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .width(90.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.2f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(audioLevel.value.coerceIn(0.05f, 1f))
                        .background(if (audioLevel.value > 0.85f) Color.Red else Color(0xFF66BB6A))
                )
            }
        }
    }
}

private data class Camera2Caps(
    val manualExposure: Boolean,
    val exposureRange: Range<Long>?,
    val isoRange: Range<Int>?,
    val minFocusDistance: Float,
    val maxDigitalZoom: Float,
    val zoomRatioRange: Range<Float>?
)

@OptIn(ExperimentalCamera2Interop::class)
private fun readCamera2Capabilities(boundCamera: Camera): Camera2Caps {
    val cam2Info = Camera2CameraInfo.from(boundCamera.cameraInfo)
    val aeModes = cam2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES)
    val aeManual = aeModes?.contains(CameraMetadata.CONTROL_AE_MODE_OFF) == true
    val expRange = cam2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
    val isoRange = cam2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
    val minFocus = cam2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 10f
    val maxDigitalZoom = cam2Info.getCameraCharacteristic(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f
    val zoomRatioRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        cam2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
    } else {
        null
    }
    return Camera2Caps(aeManual, expRange, isoRange, minFocus, maxDigitalZoom, zoomRatioRange)
}

@OptIn(ExperimentalCamera2Interop::class)
private fun discoverBackLenses(cameraInfos: List<CameraInfo>): List<BackLensOption> {
    return cameraInfos.mapNotNull { info ->
        val cam2 = Camera2CameraInfo.from(info)
        val facing = cam2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
        if (facing != CameraCharacteristics.LENS_FACING_BACK) return@mapNotNull null
        val focal = cam2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: 0f
        BackLensOption(cam2.cameraId, focal, "")
    }
        .sortedBy { it.focalLengthMm }
        .mapIndexed { idx, item ->
            val focalStr = if (item.focalLengthMm > 0f) String.format(Locale.US, "%.1fmm", item.focalLengthMm) else "L${idx + 1}"
            item.copy(label = "Lente ${idx + 1} ($focalStr)")
        }
}

@OptIn(ExperimentalCamera2Interop::class)
private fun buildCameraSelector(selectedCameraId: String?): CameraSelector {
    if (selectedCameraId == null) return CameraSelector.DEFAULT_BACK_CAMERA
    return CameraSelector.Builder()
        .addCameraFilter { infos -> infos.filter { Camera2CameraInfo.from(it).cameraId == selectedCameraId } }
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
    imageCapture: ImageCapture,
    file: File,
    executor: ExecutorService
) = suspendCancellableCoroutine<Unit> { cont ->
    val options = ImageCapture.OutputFileOptions.Builder(file).build()
    imageCapture.takePicture(
        options,
        executor,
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
