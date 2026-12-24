package com.mooncamera.app.camera

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.ShutterSpeed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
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
    66_666_666L to "1/15s"
)

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var camera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    // Available back lenses
    var backLenses by remember { mutableStateOf<List<BackLensOption>>(emptyList()) }
    var selectedCameraId by remember { mutableStateOf<String?>(null) }

    // Zoom state (hardware up to hardwareMaxZoom + software digital zoom up to 60x)
    var minZoomRatio by remember { mutableFloatStateOf(1f) }
    var hardwareMaxZoom by remember { mutableFloatStateOf(10f) }
    var desiredZoom by remember { mutableFloatStateOf(1f) }

    val effectiveMaxZoom = max(hardwareMaxZoom, EFFECTIVE_MAX_ZOOM)
    val digitalScale = if (desiredZoom > hardwareMaxZoom && hardwareMaxZoom > 0f) {
        (desiredZoom / hardwareMaxZoom).coerceAtLeast(1f)
    } else {
        1f
    }

    // Moon mode, manual exposure (Shutter + ISO) & manual infinity focus
    var isMoonMode by remember { mutableStateOf(false) }
    var showReticle by remember { mutableStateOf(true) }
    var enhanceDetail by remember { mutableStateOf(true) }

    // Camera2 manual capabilities
    var manualExposureSupported by remember { mutableStateOf(false) }
    var minExposureTimeNs by remember { mutableLongStateOf(1_000_000L) }
    var maxExposureTimeNs by remember { mutableLongStateOf(100_000_000L) }
    var minIso by remember { mutableIntStateOf(100) }
    var maxIso by remember { mutableIntStateOf(3200) }

    // Manual values for Moon Mode (Looney 11 baseline: 1/250s @ ISO 100)
    var shutterIndex by remember { mutableIntStateOf(2) } // 1/250s
    var manualIso by remember { mutableIntStateOf(100) }
    var manualFocusEnabled by remember { mutableStateOf(false) }
    var focusDistance by remember { mutableFloatStateOf(0.0f) } // 0.0f = infinity
    var minFocusDistance by remember { mutableFloatStateOf(10.0f) }

    // Fallback EV compensation if manual AE is not supported
    var exposureSupported by remember { mutableStateOf(false) }
    var minExposureIndex by remember { mutableIntStateOf(0) }
    var maxExposureIndex by remember { mutableIntStateOf(0) }
    var exposureStepEv by remember { mutableFloatStateOf(0.5f) }
    var currentExposureIndex by remember { mutableIntStateOf(0) }

    // Tap-to-focus indicator state
    var focusPoint by remember { mutableStateOf<Offset?>(null) }

    // Capture state
    var isCapturing by remember { mutableStateOf(false) }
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

    @OptIn(ExperimentalCamera2Interop::class)
    fun applyCamera2ManualSettings(cam: Camera?) {
        cam ?: return
        val cam2Control = Camera2CameraControl.from(cam.cameraControl)
        val builder = CaptureRequestOptions.Builder()

        if (isMoonMode && manualExposureSupported) {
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

        if (manualFocusEnabled) {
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

    // Bind CameraX use cases whenever lifecycleOwner or selectedCameraId changes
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

                readCamera2Capabilities(
                    boundCamera = boundCamera,
                    onCapabilities = { aeManual, expRange, isoRange, minFocusDist ->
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
                )

                val exposureState = boundCamera.cameraInfo.exposureState
                exposureSupported = exposureState.isExposureCompensationSupported
                if (exposureSupported) {
                    minExposureIndex = exposureState.exposureCompensationRange.lower
                    maxExposureIndex = exposureState.exposureCompensationRange.upper
                    exposureStepEv = exposureState.exposureCompensationStep.toFloat()
                    currentExposureIndex = exposureState.exposureCompensationIndex
                }

                applyCamera2ManualSettings(boundCamera)
            } catch (e: Exception) {
                Log.e("MoonCamera", "Error al iniciar la cámara", e)
                Toast.makeText(context, "Error al iniciar la cámara: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    // Re-apply manual Camera2 settings whenever user adjusts Moon Mode controls
    LaunchedEffect(isMoonMode, shutterIndex, manualIso, manualFocusEnabled, focusDistance, camera) {
        applyCamera2ManualSettings(camera)
    }

    // Observe hardware ZoomState LiveData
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

    // Configure pinch-to-zoom (up to 60x) and tap-to-focus on PreviewView
    DisposableEffect(camera, minZoomRatio, hardwareMaxZoom, manualFocusEnabled) {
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
                MotionEvent.ACTION_POINTER_DOWN -> {
                    isMultiTouch = true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isMultiTouch && !scaleDetector.isInProgress) {
                        val dx = event.x - downX
                        val dy = event.y - downY
                        if (dx * dx + dy * dy < 400f) {
                            if (manualFocusEnabled) {
                                // Switch back to tap AF temporarily if user explicitly taps while in manual focus
                                manualFocusEnabled = false
                            }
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

        onDispose {
            previewView.setOnTouchListener(null)
        }
    }

    // Auto-hide focus ring after 1.5s
    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(1500)
            focusPoint = null
        }
    }

    // Load thumbnail when lastPhotoUri changes
    LaunchedEffect(lastPhotoUri) {
        val uri = lastPhotoUri ?: return@LaunchedEffect
        lastPhotoBitmap = withContext(Dispatchers.IO) {
            loadThumbnail(context, uri)
        }
    }

    fun toggleMoonMode() {
        val next = !isMoonMode
        isMoonMode = next
        if (next) {
            showReticle = true
            manualFocusEnabled = true
            focusDistance = 0.0f // Lock to infinity for crisp moon
            shutterIndex = 2     // 1/250s
            manualIso = 100.coerceIn(minIso, maxIso)
            if (!manualExposureSupported && exposureSupported) {
                val targetIndex = minExposureIndex
                currentExposureIndex = targetIndex
                camera?.cameraControl?.setExposureCompensationIndex(targetIndex)
            }
        } else {
            manualFocusEnabled = false
            if (!manualExposureSupported && exposureSupported) {
                val zero = 0.coerceIn(minExposureIndex, maxExposureIndex)
                currentExposureIndex = zero
                camera?.cameraControl?.setExposureCompensationIndex(zero)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .systemBarsPadding()
    ) {
        // Camera Preview with real-time software digital zoom scale beyond hardwareMaxZoom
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

        // Lunar Reticle Overlay
        if (showReticle) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = 56.dp.toPx()
                val crosshairLen = 14.dp.toPx()
                val color = if (isMoonMode) Color(0xFFFFD54F).copy(alpha = 0.65f) else Color.White.copy(alpha = 0.45f)

                drawCircle(
                    color = color,
                    radius = radius,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
                drawLine(color, Offset(center.x - radius - crosshairLen, center.y), Offset(center.x - radius + 4.dp.toPx(), center.y), strokeWidth = 1.5.dp.toPx())
                drawLine(color, Offset(center.x + radius - 4.dp.toPx(), center.y), Offset(center.x + radius + crosshairLen, center.y), strokeWidth = 1.5.dp.toPx())
                drawLine(color, Offset(center.x, center.y - radius - crosshairLen), Offset(center.x, center.y - radius + 4.dp.toPx()), strokeWidth = 1.5.dp.toPx())
                drawLine(color, Offset(center.x, center.y + radius - 4.dp.toPx()), Offset(center.x, center.y + radius + crosshairLen), strokeWidth = 1.5.dp.toPx())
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

        // Shutter flash overlay
        AnimatedVisibility(
            visible = showShutterFlash,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.55f))
            )
        }

        // Top Bar: Moon Mode, Zoom Badge, Infinity Focus, Detail Enhance, Reticle
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = 0.5f))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = isMoonMode,
                    onClick = { toggleMoonMode() },
                    label = {
                        Text(
                            text = if (isMoonMode) "Modo Luna ON" else "Modo Luna",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.NightsStay,
                            contentDescription = "Modo Luna",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                        containerColor = Color.Black.copy(alpha = 0.6f),
                        labelColor = Color.White,
                        iconColor = Color.White
                    )
                )

                // Current / Max zoom badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    val digitalSuffix = if (digitalScale > 1.01f) " (Digital)" else ""
                    Text(
                        text = String.format(Locale.US, "%.1fx / %.0fx%s", desiredZoom, effectiveMaxZoom, digitalSuffix),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Focus Infinity toggle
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

                    IconButton(
                        onClick = { enhanceDetail = !enhanceDetail },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoFixHigh,
                            contentDescription = "Nitidez de cráteres",
                            tint = if (enhanceDetail) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.5f),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = { showReticle = !showReticle },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CenterFocusStrong,
                            contentDescription = "Mostrar guía",
                            tint = if (showReticle) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.5f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Show lens selector if Xiaomi exposes more than 1 back camera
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

        // Bottom Controls Panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Manual Shutter & ISO when Moon Mode + Manual AE are active
            if (isMoonMode && manualExposureSupported) {
                // Shutter speed slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ShutterSpeed,
                        contentDescription = "Velocidad",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = SHUTTER_PRESETS_NS[shutterIndex].second,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(56.dp)
                    )
                    Slider(
                        value = shutterIndex.toFloat(),
                        onValueChange = { shutterIndex = it.roundToInt().coerceIn(0, SHUTTER_PRESETS_NS.lastIndex) },
                        valueRange = 0f..SHUTTER_PRESETS_NS.lastIndex.toFloat(),
                        steps = SHUTTER_PRESETS_NS.size - 2,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }

                // ISO slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Brightness6,
                        contentDescription = "ISO",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "ISO $manualIso",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(56.dp)
                    )
                    val maxSliderIso = maxIso.coerceAtMost(1600).coerceAtLeast(minIso + 50)
                    Slider(
                        value = manualIso.toFloat(),
                        onValueChange = {
                            val snapped = ((it / 50f).roundToInt() * 50).coerceIn(minIso, maxSliderIso)
                            manualIso = snapped
                        },
                        valueRange = minIso.toFloat()..maxSliderIso.toFloat(),
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            } else if (exposureSupported && maxExposureIndex > minExposureIndex) {
                // Fallback EV slider when Moon Mode is OFF or device doesn't support manual AE
                val evValue = currentExposureIndex * exposureStepEv
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Brightness6,
                        contentDescription = "Exposición",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = String.format(Locale.US, "%+.1f EV", evValue),
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier.width(56.dp)
                    )
                    Slider(
                        value = currentExposureIndex.toFloat(),
                        onValueChange = { value ->
                            val idx = value.roundToInt().coerceIn(minExposureIndex, maxExposureIndex)
                            currentExposureIndex = idx
                            camera?.cameraControl?.setExposureCompensationIndex(idx)
                        },
                        valueRange = minExposureIndex.toFloat()..maxExposureIndex.toFloat(),
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }

            // Fine Infinity Focus slider when Manual Focus is enabled
            if (manualFocusEnabled) {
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
                        modifier = Modifier.width(62.dp)
                    )
                    Slider(
                        value = focusDistance.coerceIn(0f, maxFineFocus),
                        onValueChange = { focusDistance = it },
                        valueRange = 0f..maxFineFocus,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.secondary,
                            activeTrackColor = MaterialTheme.colorScheme.secondary
                        )
                    )
                }
            }

            // Quick Zoom Presets up to 60x
            val presets = remember(minZoomRatio, effectiveMaxZoom) {
                listOf(
                    1f to "1x",
                    5f to "5x",
                    10f to "10x",
                    30f to "30x",
                    effectiveMaxZoom to "60x"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                presets.forEach { (ratio, label) ->
                    val isSelected = abs(desiredZoom - ratio) < (if (ratio >= 10f) 1.5f else 0.3f)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else Color.White.copy(alpha = 0.15f)
                            )
                            .clickable { applyZoom(ratio) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) Color.Black else Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Smooth Quadratic Zoom Slider (1x..60x)
            val sliderProgress = remember(desiredZoom, minZoomRatio, effectiveMaxZoom) {
                val span = (effectiveMaxZoom - minZoomRatio).coerceAtLeast(1f)
                sqrt(((desiredZoom - minZoomRatio) / span).coerceIn(0f, 1f))
            }

            Slider(
                value = sliderProgress,
                onValueChange = { t ->
                    val span = (effectiveMaxZoom - minZoomRatio).coerceAtLeast(1f)
                    val target = minZoomRatio + span * (t * t)
                    applyZoom(target)
                },
                valueRange = 0f..1f,
                modifier = Modifier.fillMaxWidth(),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                )
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Capture Row: Thumbnail | Shutter Button | Spacer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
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
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                val shutterAlpha by animateFloatAsState(if (isCapturing) 0.5f else 1f, label = "shutter")
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .alpha(shutterAlpha)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (isMoonMode) MaterialTheme.colorScheme.primary else Color.White)
                        .clickable(enabled = !isCapturing && imageCapture != null) {
                            val capture = imageCapture ?: return@clickable
                            isCapturing = true
                            coroutineScope.launch {
                                showShutterFlash = true
                                delay(120)
                                showShutterFlash = false
                            }
                            takePhoto(
                                context = context,
                                imageCapture = capture,
                                digitalScale = digitalScale,
                                applyPostProcess = isMoonMode && enhanceDetail,
                                scope = coroutineScope,
                                onSuccess = { uri ->
                                    isCapturing = false
                                    lastPhotoUri = uri
                                    Toast.makeText(context, "Foto guardada en Galería", Toast.LENGTH_SHORT).show()
                                },
                                onError = { msg ->
                                    isCapturing = false
                                    Toast.makeText(context, "Error: $msg", Toast.LENGTH_LONG).show()
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = Color.Black,
                            strokeWidth = 3.dp
                        )
                    }
                }

                Spacer(modifier = Modifier.size(52.dp))
            }
        }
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
        BackLensOption(
            cameraId = cam2.cameraId,
            focalLengthMm = focal,
            label = ""
        )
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

private fun takePhoto(
    context: Context,
    imageCapture: ImageCapture,
    digitalScale: Float,
    applyPostProcess: Boolean,
    scope: kotlinx.coroutines.CoroutineScope,
    onSuccess: (Uri?) -> Unit,
    onError: (String) -> Unit
) {
    val name = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())

    if (digitalScale <= 1.01f && !applyPostProcess) {
        val contentValues = createMediaStoreValues(name)
        val outputOptions = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            contentValues
        ).build()

        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    onSuccess(outputFileResults.savedUri)
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e("MoonCamera", "Error al capturar foto", exception)
                    onError(exception.message ?: "No se pudo guardar la foto")
                }
            }
        )
    } else {
        val tempFile = File(context.cacheDir, "temp_moon_$name.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(tempFile).build()

        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    scope.launch(Dispatchers.IO) {
                        try {
                            val savedUri = processAndSaveToMediaStore(
                                context = context,
                                tempFile = tempFile,
                                name = name,
                                digitalScale = digitalScale,
                                applyPostProcess = applyPostProcess
                            )
                            withContext(Dispatchers.Main) {
                                onSuccess(savedUri)
                            }
                        } catch (e: Exception) {
                            Log.e("MoonCamera", "Error al procesar foto", e)
                            withContext(Dispatchers.Main) {
                                onError(e.message ?: "Error al procesar la imagen")
                            }
                        } finally {
                            tempFile.delete()
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    tempFile.delete()
                    Log.e("MoonCamera", "Error al capturar foto", exception)
                    onError(exception.message ?: "No se pudo guardar la foto")
                }
            }
        )
    }
}

private fun processAndSaveToMediaStore(
    context: Context,
    tempFile: File,
    name: String,
    digitalScale: Float,
    applyPostProcess: Boolean
): Uri? {
    val exif = ExifInterface(tempFile.absolutePath)
    val orientation = exif.getAttributeInt(
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.ORIENTATION_NORMAL
    )
    val rotationDegrees = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }

    val rawBitmap = BitmapFactory.decodeFile(tempFile.absolutePath)
        ?: throw IllegalStateException("No se pudo decodificar la captura")

    val orientedBitmap = if (rotationDegrees != 0f) {
        val matrix = Matrix().apply { postRotate(rotationDegrees) }
        Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true).also {
            if (it != rawBitmap) rawBitmap.recycle()
        }
    } else {
        rawBitmap
    }

    val cropped = if (digitalScale > 1.01f) {
        val cropW = (orientedBitmap.width / digitalScale).roundToInt().coerceAtLeast(1)
        val cropH = (orientedBitmap.height / digitalScale).roundToInt().coerceAtLeast(1)
        val left = ((orientedBitmap.width - cropW) / 2).coerceAtLeast(0)
        val top = ((orientedBitmap.height - cropH) / 2).coerceAtLeast(0)
        Bitmap.createBitmap(orientedBitmap, left, top, cropW, cropH).also {
            if (it != orientedBitmap) orientedBitmap.recycle()
        }
    } else {
        orientedBitmap
    }

    val finalBitmap = if (applyPostProcess) {
        enhanceMoonDetail(cropped).also {
            if (it != cropped) cropped.recycle()
        }
    } else {
        cropped
    }

    val values = createMediaStoreValues(name)
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: throw IllegalStateException("No se pudo crear el archivo en la galería")

    context.contentResolver.openOutputStream(uri)?.use { out ->
        finalBitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
    }
    finalBitmap.recycle()
    return uri
}

/**
 * Pure algorithmic post-processing (no AI):
 * Applies a subtle contrast curve + 3x3 Unsharp Mask to bring out lunar craters.
 */
private fun enhanceMoonDetail(src: Bitmap): Bitmap {
    val w = src.width
    val h = src.height
    if (w < 3 || h < 3) return src

    val pixels = IntArray(w * h)
    src.getPixels(pixels, 0, w, 0, 0, w, h)
    val out = IntArray(w * h)

    val sharpenAmount = 0.65f
    val contrast = 1.15f

    for (y in 0 until h) {
        for (x in 0 until w) {
            val idx = y * w + x
            val c = pixels[idx]
            val a = c ushr 24 and 0xFF
            var r = (c ushr 16 and 0xFF).toFloat()
            var g = (c ushr 8 and 0xFF).toFloat()
            var b = (c and 0xFF).toFloat()

            if (x in 1 until (w - 1) && y in 1 until (h - 1)) {
                val top = pixels[(y - 1) * w + x]
                val bot = pixels[(y + 1) * w + x]
                val lft = pixels[y * w + (x - 1)]
                val rgt = pixels[y * w + (x + 1)]

                val avgR = ((top ushr 16 and 0xFF) + (bot ushr 16 and 0xFF) + (lft ushr 16 and 0xFF) + (rgt ushr 16 and 0xFF)) * 0.25f
                val avgG = ((top ushr 8 and 0xFF) + (bot ushr 8 and 0xFF) + (lft ushr 8 and 0xFF) + (rgt ushr 8 and 0xFF)) * 0.25f
                val avgB = ((top and 0xFF) + (bot and 0xFF) + (lft and 0xFF) + (rgt and 0xFF)) * 0.25f

                r += (r - avgR) * sharpenAmount
                g += (g - avgG) * sharpenAmount
                b += (b - avgB) * sharpenAmount
            }

            // Subtle contrast around midtones while preserving dark sky
            r = (((r / 255f) - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f).pow(1.0f) * 255f
            g = (((g / 255f) - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f).pow(1.0f) * 255f
            b = (((b / 255f) - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f).pow(1.0f) * 255f

            val ri = r.roundToInt().coerceIn(0, 255)
            val gi = g.roundToInt().coerceIn(0, 255)
            val bi = b.roundToInt().coerceIn(0, 255)
            out[idx] = (a shl 24) or (ri shl 16) or (gi shl 8) or bi
        }
    }

    return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
}

private fun createMediaStoreValues(name: String): ContentValues {
    return ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "IMG_MOON_$name")
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ModoLuna")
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
