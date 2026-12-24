package com.mooncamera.app.camera

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.Toast
import androidx.camera.core.Camera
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
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PhotoLibrary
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var camera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    // Zoom state
    var minZoomRatio by remember { mutableFloatStateOf(1f) }
    var maxZoomRatio by remember { mutableFloatStateOf(1f) }
    var currentZoomRatio by remember { mutableFloatStateOf(1f) }
    var currentLinearZoom by remember { mutableFloatStateOf(0f) }

    // Moon mode & exposure state
    var isMoonMode by remember { mutableStateOf(false) }
    var showReticle by remember { mutableStateOf(true) }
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

    // Bind CameraX use cases
    LaunchedEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()

            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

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

                val exposureState = boundCamera.cameraInfo.exposureState
                exposureSupported = exposureState.isExposureCompensationSupported
                if (exposureSupported) {
                    minExposureIndex = exposureState.exposureCompensationRange.lower
                    maxExposureIndex = exposureState.exposureCompensationRange.upper
                    exposureStepEv = exposureState.exposureCompensationStep.toFloat()
                    currentExposureIndex = exposureState.exposureCompensationIndex
                }
            } catch (e: Exception) {
                Log.e("MoonCamera", "Error al iniciar la cámara", e)
                Toast.makeText(context, "Error al iniciar la cámara: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    // Observe ZoomState LiveData
    DisposableEffect(camera, lifecycleOwner) {
        val cam = camera
        if (cam == null) {
            onDispose { }
        } else {
            val observer = Observer<androidx.camera.core.ZoomState> { state ->
                minZoomRatio = state.minZoomRatio
                maxZoomRatio = state.maxZoomRatio
                currentZoomRatio = state.zoomRatio
                currentLinearZoom = state.linearZoom
            }
            cam.cameraInfo.zoomState.observe(lifecycleOwner, observer)
            onDispose {
                cam.cameraInfo.zoomState.removeObserver(observer)
            }
        }
    }

    // Configure pinch-to-zoom and tap-to-focus on PreviewView
    DisposableEffect(camera) {
        val scaleDetector = ScaleGestureDetector(
            context,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val cam = camera ?: return false
                    val newZoom = (currentZoomRatio * detector.scaleFactor)
                        .coerceIn(minZoomRatio, maxZoomRatio)
                    cam.cameraControl.setZoomRatio(newZoom)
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

    // Helper to toggle Moon Mode
    fun toggleMoonMode() {
        val next = !isMoonMode
        isMoonMode = next
        val cam = camera ?: return
        if (exposureSupported) {
            val targetIndex = if (next) {
                // Lower exposure (~70% toward minimum) to avoid blowing out the bright moon
                (minExposureIndex * 0.7f).roundToInt().coerceIn(minExposureIndex, maxExposureIndex)
            } else {
                0.coerceIn(minExposureIndex, maxExposureIndex)
            }
            currentExposureIndex = targetIndex
            cam.cameraControl.setExposureCompensationIndex(targetIndex)
        }
        if (next) {
            showReticle = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .systemBarsPadding()
    ) {
        // Camera Preview
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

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
                // Crosshair ticks outside circle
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

        // Top Bar: Moon Mode toggle, Reticle toggle, Max Zoom info badge
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = isMoonMode,
                onClick = { toggleMoonMode() },
                label = {
                    Text(
                        text = if (isMoonMode) "Modo Luna ON" else "Modo Luna",
                        fontWeight = FontWeight.SemiBold
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.NightsStay,
                        contentDescription = "Modo Luna",
                        modifier = Modifier.size(18.dp)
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
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = String.format(Locale.US, "%.1fx / %.0fx Máx", currentZoomRatio, maxZoomRatio),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            IconButton(onClick = { showReticle = !showReticle }) {
                Icon(
                    imageVector = Icons.Default.CenterFocusStrong,
                    contentDescription = "Mostrar guía",
                    tint = if (showReticle) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.6f)
                )
            }
        }

        // Bottom Controls Panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Exposure Slider (EV)
            if (exposureSupported && maxExposureIndex > minExposureIndex) {
                val evValue = currentExposureIndex * exposureStepEv
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Brightness6,
                        contentDescription = "Exposición",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = String.format(Locale.US, "%+.1f EV", evValue),
                        color = Color.White,
                        fontSize = 12.sp,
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

            // Quick Zoom Presets
            val presets = remember(minZoomRatio, maxZoomRatio) {
                buildList {
                    add(1f to "1x")
                    if (maxZoomRatio >= 2f) add(2f to "2x")
                    if (maxZoomRatio >= 5f) add(5f to "5x")
                    if (maxZoomRatio >= 10f) add(10f to "10x")
                    if (maxZoomRatio > 1f) add(maxZoomRatio to "Máx")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                presets.forEach { (ratio, label) ->
                    val isSelected = kotlin.math.abs(currentZoomRatio - ratio) < (if (ratio >= 10f) 0.8f else 0.25f)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else Color.White.copy(alpha = 0.15f)
                            )
                            .clickable {
                                camera?.cameraControl?.setZoomRatio(ratio.coerceIn(minZoomRatio, maxZoomRatio))
                            }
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

            // Fine Zoom Slider (uses CameraX linearZoom 0..1 for smooth perceptual zoom)
            Slider(
                value = currentLinearZoom,
                onValueChange = { linear ->
                    camera?.cameraControl?.setLinearZoom(linear.coerceIn(0f, 1f))
                },
                valueRange = 0f..1f,
                modifier = Modifier.fillMaxWidth(),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                )
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Capture Row: Thumbnail | Shutter Button | Spacer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Last photo thumbnail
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

                // Shutter Button
                val shutterAlpha by animateFloatAsState(if (isCapturing) 0.5f else 1f, label = "shutter")
                Box(
                    modifier = Modifier
                        .size(74.dp)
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

                // Symmetry spacer
                Spacer(modifier = Modifier.size(52.dp))
            }
        }
    }
}

private fun takePhoto(
    context: Context,
    imageCapture: ImageCapture,
    onSuccess: (Uri?) -> Unit,
    onError: (String) -> Unit
) {
    val name = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())
    val contentValues = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "IMG_MOON_$name")
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ModoLuna")
        }
    }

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
