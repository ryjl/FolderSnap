package com.foldersnap.app.ui.camera

import android.app.Application
import android.content.Context
import android.media.MediaActionSound
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Grid4x4
import androidx.compose.material.icons.filled.Grid3x3
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Hd
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.rotate

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.foldersnap.app.MainActivity
import com.foldersnap.app.data.local.SettingsDataStore
import com.foldersnap.app.data.repository.ProjectRepository
import com.foldersnap.app.util.PermissionHelper
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

@Composable
fun CameraScreen(
    relativePath: String,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    val repository = remember { ProjectRepository(context) }
    val settingsDataStore = remember { SettingsDataStore(context) }

    val viewModel: CameraViewModel = viewModel(
        factory = CameraViewModelFactory(
            application = context.applicationContext as Application,
            repository = repository,
            settingsDataStore = settingsDataStore,
            folderSubPath = relativePath
        )
    )

    val uiState by viewModel.uiState.collectAsState()

    var hasCameraPermission by remember { mutableStateOf(PermissionHelper.hasCameraPermission(context)) }
    var hasLocationPermission by remember { mutableStateOf(PermissionHelper.hasLocationPermission(context)) }

    // Shutter Sound helper
    val mediaActionSound = remember { MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) } }

    // Flash screen state
    var showFlashEffect by remember { mutableStateOf(false) }

    // Confirmation exit dialog
    var showExitConfirmDialog by remember { mutableStateOf(false) }

    // Resolution dropdown menu state
    var showResolutionMenu by remember { mutableStateOf(false) }

    // Settings panel collapsed/expanded state
    var isSettingsExpanded by remember { mutableStateOf(false) }
    val rotationAngle by animateFloatAsState(targetValue = if (isSettingsExpanded) 180f else 0f)

    // GPS location request launcher if geotagging enabled
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        hasLocationPermission = permissions.values.all { it }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    // Check camera permission
    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }

    // Check location permission optionally based on settings
    LaunchedEffect(uiState.settings.geotagging) {
        if (uiState.settings.geotagging && !hasLocationPermission) {
            locationPermissionLauncher.launch(PermissionHelper.LOCATION_PERMISSIONS)
        }
    }

    // Standard CameraX configurations
    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    var imageCapture: ImageCapture? by remember { mutableStateOf(null) }
    var lensFacing by remember { mutableStateOf(CameraSelector.LENS_FACING_BACK) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    var camera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    var zoomState by remember { mutableStateOf<androidx.camera.core.ZoomState?>(null) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    LaunchedEffect(camera) {
        camera?.cameraInfo?.zoomState?.observe(lifecycleOwner) { state ->
            zoomState = state
        }
    }

    var currentRotationState by remember { mutableStateOf(android.view.Surface.ROTATION_0) }

    val orientationEventListener = remember {
        object : android.view.OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == android.view.OrientationEventListener.ORIENTATION_UNKNOWN) return
                val rotation = when (orientation) {
                    in 45 until 135 -> android.view.Surface.ROTATION_270
                    in 135 until 225 -> android.view.Surface.ROTATION_180
                    in 225 until 315 -> android.view.Surface.ROTATION_90
                    else -> android.view.Surface.ROTATION_0
                }
                currentRotationState = rotation
                imageCapture?.targetRotation = rotation
            }
        }
    }

    DisposableEffect(orientationEventListener) {
        if (orientationEventListener.canDetectOrientation()) {
            orientationEventListener.enable()
        }
        onDispose {
            orientationEventListener.disable()
        }
    }

    LaunchedEffect(lensFacing, hasCameraPermission, lifecycleOwner, uiState.settings.cameraAspectRatio, uiState.settings.cameraResolution) {
        if (!hasCameraPermission) return@LaunchedEffect
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            
            val ratio = if (uiState.settings.cameraAspectRatio == "16_9") {
                androidx.camera.core.AspectRatio.RATIO_16_9
            } else {
                androidx.camera.core.AspectRatio.RATIO_4_3
            }

            val preview = Preview.Builder()
                .setTargetAspectRatio(ratio)
                .build()

            val captureMode = if (uiState.settings.cameraResolution == "HIGH" || uiState.settings.cameraResolution == "UHD") {
                ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            } else {
                ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            }
            val newImageCaptureBuilder = ImageCapture.Builder()
                .setCaptureMode(captureMode)
                .setTargetAspectRatio(ratio)
                .setTargetRotation(currentRotationState)

            val newImageCapture = newImageCaptureBuilder.build()
            imageCapture = newImageCapture

            val cameraSelector = CameraSelector.Builder()
                .requireLensFacing(lensFacing)
                .build()

            try {
                cameraProvider.unbindAll()
                val boundCamera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    preview,
                    newImageCapture
                )
                camera = boundCamera
                // Set surface provider after binding to avoid race conditions during lifecycle transitions
                preview.setSurfaceProvider(previewView.surfaceProvider)
            } catch (exc: Exception) {
                android.util.Log.e("CameraScreen", "Failed to bind CameraX use cases to lifecycle", exc)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
            mediaActionSound.release()
        }
    }

    // Intercept back presses
    BackHandler {
        if (uiState.sessionPhotoCount > 0) {
            showExitConfirmDialog = true
        } else {
            onNavigateBack()
        }
    }

    // Extracted trigger shutter lambda
    val triggerShutter = remember(imageCapture, uiState.isCapturing, uiState.settings.shutterSound, uiState.settings.hapticFeedback) {
        {
            if (!uiState.isCapturing) {
                imageCapture?.let { cap ->
                    if (uiState.settings.shutterSound) {
                        mediaActionSound.play(MediaActionSound.SHUTTER_CLICK)
                    }
                    if (uiState.settings.hapticFeedback) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }

                    viewModel.capturePhoto(
                        imageCapture = cap,
                        executor = cameraExecutor,
                        onSuccess = {
                            showFlashEffect = true
                            context.mainExecutor.execute {
                                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                                    showFlashEffect = false
                                }, 80)
                            }
                        },
                        onError = { exc ->
                            context.mainExecutor.execute {
                                android.widget.Toast.makeText(
                                    context,
                                    "拍照失败: ${exc.localizedMessage}",
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    )
                } ?: run {
                    android.widget.Toast.makeText(context, "相机尚未就绪，请稍候...", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Listen to hardware volume keys for shutter
    LaunchedEffect(triggerShutter) {
        MainActivity.onVolumeKeyPressed = {
            triggerShutter()
            true // Consumed
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            MainActivity.onVolumeKeyPressed = null
        }
    }

    if (!hasCameraPermission) {
        // Fallback view for missing permissions
        Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Text("需要相机权限以拍摄照片", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("授予权限")
                }
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // 1. Full-screen CameraX Preview View with Pinch-to-zoom gesture support
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) {
                            zoomState?.let { currentZoomState ->
                                val currentRatio = currentZoomState.zoomRatio
                                val minZoom = currentZoomState.minZoomRatio
                                val maxZoom = currentZoomState.maxZoomRatio
                                val newRatio = (currentRatio * zoom).coerceIn(minZoom, maxZoom)
                                camera?.cameraControl?.setZoomRatio(newRatio)
                            }
                        }
                    }
                }
        )

        // 2. Overlay Grids (thirds or golden ratio)
        if (uiState.settings.showGrid) {
            RuleOverlayCanvas(isThirds = true) // Set to Rule of Thirds
        }

        // 3. Shutter Flash Feedback
        AnimatedVisibility(
            visible = showFlashEffect,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.8f))
            )
        }

        // 4. Top controls overlay (Semi-transparent bar indicating path and photo count)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.5f))
                .padding(top = 40.dp, bottom = 12.dp, start = 16.dp, end = 16.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                if (uiState.sessionPhotoCount > 0) {
                    showExitConfirmDialog = true
                } else {
                    onNavigateBack()
                }
            }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
            }
            
            Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(
                    text = if (relativePath.isEmpty()) "根目录" else relativePath.substringAfterLast('/'),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "Pictures/FolderSnap/$relativePath",
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1
                )
            }

            // Photo Count Badge
            Box(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "本次: ${uiState.sessionPhotoCount}",
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // 5. Zoom status display in viewfinder (when zoom is not 1x)
        val currentZoom = zoomState?.zoomRatio ?: 1f
        if (currentZoom > 1.05f) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 180.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = String.format(java.util.Locale.US, "%.1fx", currentZoom),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // 6. Translucent floating preset chips centered above shutter bar
        val minZoom = zoomState?.minZoomRatio ?: 1f
        val maxZoom = zoomState?.maxZoomRatio ?: 8f
        val presets = listOf(1f, 2f, 4f, 8f).filter { it in minZoom..maxZoom }

        if (presets.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 140.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    presets.forEach { preset ->
                        val isSelected = kotlin.math.abs(currentZoom - preset) < 0.15f
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.2f)
                                )
                                .clickable {
                                    camera?.cameraControl?.setZoomRatio(preset)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${preset.toInt()}x",
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else Color.White,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 7. Right-hand settings column (grid, volume, vibrate, GPS, aspect ratio, HD) and Resolution selector popover
        val scope = rememberCoroutineScope()
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 140.dp),
            contentAlignment = Alignment.BottomEnd
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Resolution Quick Menu (shown on the left of settings column)
                AnimatedVisibility(
                    visible = showResolutionMenu && isSettingsExpanded,
                    enter = fadeIn() + androidx.compose.animation.slideInHorizontally(initialOffsetX = { it / 2 }),
                    exit = fadeOut() + androidx.compose.animation.slideOutHorizontally(targetOffsetX = { it / 2 })
                ) {
                    Column(
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                            .padding(8.dp)
                            .width(200.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = "照片分辨率设置",
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        
                        val currentRes = uiState.settings.cameraResolution
                        val resolutionOptions = listOf(
                            Triple("UHD", "超清 4K / UHD", "最高解析度，适合文字归档"),
                            Triple("FHD", "高清 1080P / FHD", "清晰度佳，适合标准文件"),
                            Triple("HD", "标清 720P / HD", "文件较小，适合快速预览")
                        )
                        
                        resolutionOptions.forEach { (key, label, desc) ->
                            val isSelected = currentRes == key || (key == "UHD" && (currentRes == "HIGH" || currentRes != "FHD" && currentRes != "HD"))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSelected) Color.White.copy(alpha = 0.15f) else Color.Transparent
                                    )
                                    .clickable {
                                        scope.launch {
                                            settingsDataStore.updateCameraResolution(key)
                                            showResolutionMenu = false
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = desc,
                                    color = Color.White.copy(alpha = 0.6f),
                                    style = MaterialTheme.typography.bodySmall,
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }
                }
                
                Spacer(modifier = Modifier.width(12.dp))
                
                Column(
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AnimatedVisibility(
                        visible = isSettingsExpanded,
                        enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // 1. Grid Line Toggle
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        settingsDataStore.updateShowGrid(!uiState.settings.showGrid)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (uiState.settings.showGrid) Icons.Default.Grid4x4 else Icons.Default.Grid3x3,
                                    contentDescription = "网格线",
                                    tint = if (uiState.settings.showGrid) Color.White else Color.White.copy(alpha = 0.5f)
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // 2. Shutter Sound Toggle
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        settingsDataStore.updateShutterSound(!uiState.settings.shutterSound)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (uiState.settings.shutterSound) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                                    contentDescription = "快门声音",
                                    tint = if (uiState.settings.shutterSound) Color.White else Color.White.copy(alpha = 0.5f)
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // 3. Vibration Toggle
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        settingsDataStore.updateHapticFeedback(!uiState.settings.hapticFeedback)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Vibration,
                                    contentDescription = "触感反馈",
                                    tint = if (uiState.settings.hapticFeedback) Color.White else Color.White.copy(alpha = 0.5f)
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // 4. GPS Geotagging Toggle
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        val nextValue = !uiState.settings.geotagging
                                        settingsDataStore.updateGeotagging(nextValue)
                                        if (nextValue && !PermissionHelper.hasLocationPermission(context)) {
                                            locationPermissionLauncher.launch(PermissionHelper.LOCATION_PERMISSIONS)
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (uiState.settings.geotagging) Icons.Default.LocationOn else Icons.Default.LocationOff,
                                    contentDescription = "地理位置",
                                    tint = if (uiState.settings.geotagging && hasLocationPermission) Color.White else Color.White.copy(alpha = 0.5f)
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // 5. Ratio Toggle (4:3 vs 16:9)
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        val nextRatio = if (uiState.settings.cameraAspectRatio == "4_3") "16_9" else "4_3"
                                        settingsDataStore.updateCameraAspectRatio(nextRatio)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AspectRatio,
                                    contentDescription = "画幅比例",
                                    tint = if (uiState.settings.cameraAspectRatio == "16_9") Color.White else Color.White.copy(alpha = 0.5f)
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // 6. HD Resolution Selector Button
                            IconButton(
                                onClick = {
                                    showResolutionMenu = !showResolutionMenu
                                }
                            ) {
                                val isHDActive = uiState.settings.cameraResolution == "UHD" || uiState.settings.cameraResolution == "HIGH" || uiState.settings.cameraResolution == "FHD"
                                Icon(
                                    imageVector = Icons.Default.Hd,
                                    contentDescription = "分辨率选择",
                                    tint = if (isHDActive) Color.White else Color.White.copy(alpha = 0.5f)
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    // Gear icon at bottom, always visible
                    IconButton(
                        onClick = {
                            isSettingsExpanded = !isSettingsExpanded
                            if (!isSettingsExpanded) {
                                showResolutionMenu = false
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "相机设置",
                            tint = Color.White,
                            modifier = Modifier.rotate(rotationAngle)
                        )
                    }
                }
            }
        }

        // 8. Bottom Control panel overlay
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(vertical = 24.dp, horizontal = 24.dp)
                .align(Alignment.BottomCenter),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Item: Last photo taken thumbnail
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .border(2.dp, Color.White, RoundedCornerShape(8.dp))
                    .background(Color.DarkGray)
            ) {
                if (uiState.lastPhotoUri != null) {
                    AsyncImage(
                        model = uiState.lastPhotoUri,
                        contentDescription = "预览照片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clickable {
                            onNavigateBack()
                        }
                    )
                } else {
                    Icon(
                        Icons.Default.PhotoLibrary,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Center Item: Circular Shutter Button
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f))
                    .border(4.dp, Color.White, CircleShape)
                    .clickable(enabled = !uiState.isCapturing) {
                        triggerShutter()
                    },
                contentAlignment = Alignment.Center
            ) {
                if (uiState.isCapturing) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(40.dp))
                } else {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Right Item: Lens Flip selector (front/back camera toggling)
            IconButton(
                onClick = {
                    lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                        CameraSelector.LENS_FACING_FRONT
                    } else {
                        CameraSelector.LENS_FACING_BACK
                    }
                },
                modifier = Modifier
                    .size(56.dp)
                    .background(Color.White.copy(alpha = 0.15f), CircleShape)
            ) {
                Icon(
                    Icons.Default.FlipCameraAndroid,
                    contentDescription = "切换摄像头",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        // 9. Confirmation dialog on exit
        if (showExitConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showExitConfirmDialog = false },
                title = { Text("确认退出相机？") },
                text = { Text("本次会话已拍摄了 ${uiState.sessionPhotoCount} 张照片。退出后将返回目录列表。") },
                confirmButton = {
                    TextButton(onClick = {
                        showExitConfirmDialog = false
                        onNavigateBack()
                    }) {
                        Text("确定")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showExitConfirmDialog = false }) {
                        Text("取消")
                    }
                }
            )
        }
    }
}

@Composable
fun RuleOverlayCanvas(isThirds: Boolean) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height

        val linePoints = if (isThirds) {
            listOf(0.333f, 0.666f)
        } else {
            // Golden Ratio
            listOf(0.382f, 0.618f)
        }

        // Draw vertical lines
        linePoints.forEach { fraction ->
            val x = width * fraction
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = Offset(x, 0f),
                end = Offset(x, height),
                strokeWidth = 1.5.dp.toPx()
            )
        }

        // Draw horizontal lines
        linePoints.forEach { fraction ->
            val y = height * fraction
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = Offset(0f, y),
                end = Offset(width, y),
                strokeWidth = 1.5.dp.toPx()
            )
        }
    }
}
