package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.ImmersiveDialogEffect
import com.example.utils.QrCodeAnalyzer
import com.example.utils.QrCodeUtils

@Composable
fun QrCodeDisplayDialog(
    deviceId: String,
    sharedSecret: String,
    onDismiss: () -> Unit
) {
    val qrPayload = "$deviceId|$sharedSecret"
    val qrBitmap = remember(qrPayload) { QrCodeUtils.generateQrCode(qrPayload) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ImmersiveDialogEffect()
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF0A2E1C).copy(alpha = 0.98f),
                    border = BorderStroke(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .widthIn(max = 380.dp)
                        .padding(vertical = 12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "رمز الربط السريع",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFD4AF37)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "امسح هذا الرمز من الجهاز الآخر للربط فوراً",
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                        Spacer(modifier = Modifier.height(24.dp))

                        if (qrBitmap != null) {
                            Surface(
                                color = Color.White,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .padding(8.dp)
                                    .border(2.dp, Color(0xFFD4AF37), RoundedCornerShape(16.dp))
                            ) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "QR Code",
                                    modifier = Modifier.size(220.dp).padding(16.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        Text(
                            text = "ID: $deviceId",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.5f)
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFD4AF37),
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("إغلاق", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QrScannerDialog(
    onQrScanned: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted -> hasCameraPermission = granted }
    )

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ImmersiveDialogEffect()
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color.Black
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (hasCameraPermission) {
                        var hasScanned by remember { mutableStateOf(false) }
                        val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

                        val qrAnalyzer = remember {
                            QrCodeAnalyzer { result ->
                                if (!hasScanned) {
                                    hasScanned = true
                                    mainExecutor.execute {
                                        onQrScanned(result)
                                    }
                                }
                            }
                        }

                        AndroidView(
                            factory = { ctx ->
                                TextureView(ctx).apply {
                                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                        private var cameraDevice: CameraDevice? = null
                                        private var captureSession: CameraCaptureSession? = null
                                        private var imageReader: ImageReader? = null
                                        private var bgThread: HandlerThread? = null
                                        private var bgHandler: Handler? = null

                                        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                                            startCamera(ctx, surface)
                                        }

                                        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}

                                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                            stopCamera()
                                            return true
                                        }

                                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}

                                        @SuppressLint("MissingPermission")
                                        private fun startCamera(context: Context, surfaceTexture: SurfaceTexture) {
                                            try {
                                                val thread = HandlerThread("QrCameraThread").also { it.start() }
                                                bgThread = thread
                                                val handler = Handler(thread.looper)
                                                bgHandler = handler

                                                val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                                                val cameraId = manager.cameraIdList.firstOrNull { id ->
                                                    val chars = manager.getCameraCharacteristics(id)
                                                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                                                } ?: manager.cameraIdList.firstOrNull() ?: return

                                                surfaceTexture.setDefaultBufferSize(1280, 720)
                                                val previewSurface = Surface(surfaceTexture)

                                                val reader = ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 2)
                                                imageReader = reader
                                                reader.setOnImageAvailableListener({ r ->
                                                    val img = try { r.acquireLatestImage() } catch (_: Exception) { null }
                                                    if (img != null) {
                                                        qrAnalyzer.analyzeImage(img)
                                                    }
                                                }, handler)

                                                manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                                                    override fun onOpened(camera: CameraDevice) {
                                                        cameraDevice = camera
                                                        try {
                                                            val targets = listOf(previewSurface, reader.surface)
                                                            val requestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                                                addTarget(previewSurface)
                                                                addTarget(reader.surface)
                                                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                                                            }
                                                            @Suppress("DEPRECATION")
                                                            camera.createCaptureSession(targets, object : CameraCaptureSession.StateCallback() {
                                                                override fun onConfigured(session: CameraCaptureSession) {
                                                                    if (cameraDevice == null) return
                                                                    captureSession = session
                                                                    try {
                                                                        session.setRepeatingRequest(requestBuilder.build(), null, handler)
                                                                    } catch (_: Exception) {}
                                                                }
                                                                override fun onConfigureFailed(session: CameraCaptureSession) {}
                                                            }, handler)
                                                        } catch (_: Exception) {}
                                                    }

                                                    override fun onDisconnected(camera: CameraDevice) {
                                                        camera.close()
                                                        cameraDevice = null
                                                    }

                                                    override fun onError(camera: CameraDevice, error: Int) {
                                                        camera.close()
                                                        cameraDevice = null
                                                    }
                                                }, handler)
                                            } catch (_: Exception) {}
                                        }

                                        private fun stopCamera() {
                                            try { captureSession?.close() } catch (_: Exception) {}
                                            captureSession = null
                                            try { cameraDevice?.close() } catch (_: Exception) {}
                                            cameraDevice = null
                                            try { imageReader?.close() } catch (_: Exception) {}
                                            imageReader = null
                                            try { bgThread?.quitSafely() } catch (_: Exception) {}
                                            bgThread = null
                                            bgHandler = null
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        // Laser scanning vertical animation variables
                        val infiniteTransition = rememberInfiniteTransition(label = "laser_animation")
                        val laserY by infiniteTransition.animateFloat(
                            initialValue = 0.05f,
                            targetValue = 0.95f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(2000, easing = LinearEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "laser_y"
                        )

                        // Scanner Overlay
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.5f))
                        ) {
                            // Central scanning area
                            Box(
                                modifier = Modifier
                                    .size(260.dp)
                                    .align(Alignment.Center)
                                    .background(Color.Transparent)
                            ) {
                                // Beautiful target box with Gold styling
                                Surface(
                                    modifier = Modifier.fillMaxSize(),
                                    color = Color.Transparent,
                                    border = BorderStroke(2.5.dp, Color(0xFFD4AF37)),
                                    shape = RoundedCornerShape(24.dp)
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        // Animated Laser scanning line
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(3.dp)
                                                .align(Alignment.TopCenter)
                                                .offset(y = 260.dp * laserY)
                                                .background(
                                                    brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                                                        colors = listOf(
                                                            Color(0xFFD4AF37).copy(alpha = 0.1f),
                                                            Color(0xFFD4AF37),
                                                            Color(0xFFD4AF37).copy(alpha = 0.1f)
                                                        )
                                                    )
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "يجب تفعيل صلاحية الكاميرا للمسح",
                            color = Color.White,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    // Close Controls
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(24.dp)
                            .size(44.dp)
                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50))
                            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(50))
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White, modifier = Modifier.size(22.dp))
                    }

                    // Beautiful translucent guidance instruction pill at the bottom
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 80.dp)
                            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(50))
                            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                            .padding(horizontal = 24.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "وجه الكاميرا نحو رمز QR لربط الجهاز الآخر تلقائياً",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
