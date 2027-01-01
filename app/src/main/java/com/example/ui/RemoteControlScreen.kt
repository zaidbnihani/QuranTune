package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.MultiRoomAudioManager
import com.example.data.RemoteControlWebServer
import com.example.utils.QrCodeUtils

@Composable
fun RemoteWebControlFullScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    BackHandler { onBack() }

    val isRunning by RemoteControlWebServer.isRunning.collectAsStateWithLifecycle()
    val serverUrls by RemoteControlWebServer.serverUrls.collectAsStateWithLifecycle()
    val activePort by RemoteControlWebServer.activePort.collectAsStateWithLifecycle()
    val lastAction by RemoteControlWebServer.lastRemoteAction.collectAsStateWithLifecycle()
    val connectedReceivers by MultiRoomAudioManager.connectedReceivers.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        if (!RemoteControlWebServer.isRunning.value) {
            RemoteControlWebServer.start(context)
        } else {
            RemoteControlWebServer.refreshUrls()
        }
    }

    val primaryUrl = serverUrls.firstOrNull()
    val qrBitmap = remember(primaryUrl) {
        primaryUrl?.let { QrCodeUtils.generateQrCode(it) }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF062516),
                            Color(0xFF041A0F),
                            Color(0xFF020E08)
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .align(Alignment.TopCenter)
            ) {
                Spacer(modifier = Modifier.height(42.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("remote_web_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color(0xFFD4AF37)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.remote_web_title),
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFD4AF37)
                        )
                        Text(
                            text = stringResource(R.string.remote_web_subtitle),
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF072315),
                        border = BorderStroke(
                            1.2.dp,
                            if (isRunning) Color(0xFF81C784).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.2f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isRunning) Color(0xFF2E7D32).copy(alpha = 0.35f)
                                            else Color.White.copy(alpha = 0.08f)
                                        )
                                        .border(
                                            1.2.dp,
                                            if (isRunning) Color(0xFF81C784) else Color.White.copy(alpha = 0.3f),
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Router,
                                        contentDescription = null,
                                        tint = if (isRunning) Color(0xFF81C784) else Color.White.copy(alpha = 0.7f)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isRunning) "بوابة التحكم عن بعد مفعّلة (منفذ $activePort)" else "بوابة التحكم متوقفة",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isRunning) Color(0xFFC8E6C9) else Color.White
                                    )
                                    Text(
                                        text = if (connectedReceivers.isNotEmpty()) {
                                            "سيتم البث المتزامن على هذا الجهاز + ${connectedReceivers.size} نقطة اتصال"
                                        } else {
                                            "يعمل على شبكة الواي فاي المحلية بالمنزل بدون إنترنت"
                                        },
                                        fontSize = 12.sp,
                                        color = Color.White.copy(alpha = 0.72f)
                                    )
                                }
                            }

                            Button(
                                onClick = { RemoteControlWebServer.toggle(context) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("toggle_remote_web_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isRunning) Color(0xFFEF5350).copy(alpha = 0.22f) else Color(0xFF2E7D32).copy(alpha = 0.45f),
                                    contentColor = if (isRunning) Color(0xFFFF8A80) else Color(0xFFC8E6C9)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    1.2.dp,
                                    if (isRunning) Color(0xFFEF5350).copy(alpha = 0.7f) else Color(0xFF81C784).copy(alpha = 0.8f)
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PowerSettingsNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isRunning) "إيقاف خادم التحكم عن بعد" else "تشغيل خادم التحكم عن بعد",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }

                    if (isRunning) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF072315),
                            border = BorderStroke(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.55f))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "افتح الرابط التالي من متصفح أي هاتف أو كمبيوتر على نفس شبكة البيت",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFFFDF7A),
                                    textAlign = TextAlign.Center
                                )

                                if (serverUrls.isEmpty()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.Wifi, contentDescription = null, tint = Color(0xFFFF8A80), modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "تأكد من الاتصال بشبكة الواي فاي المنزلية أو تشغيل نقطة اتصال",
                                            fontSize = 12.5.sp,
                                            color = Color(0xFFFF8A80),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                } else {
                                    serverUrls.forEach { url ->
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    copyUrlToClipboard(context, url)
                                                },
                                            shape = RoundedCornerShape(12.dp),
                                            color = Color.Black.copy(alpha = 0.35f),
                                            border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.45f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = url,
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFFFDF7A),
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Icon(
                                                    imageVector = Icons.Default.ContentCopy,
                                                    contentDescription = "نسخ الرابط",
                                                    tint = Color(0xFFD4AF37),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = { primaryUrl?.let { copyUrlToClipboard(context, it) } },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("copy_remote_url_button"),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFFD4AF37).copy(alpha = 0.22f),
                                                contentColor = Color(0xFFFFDF7A)
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.6f))
                                        ) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("نسخ الرابط", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                primaryUrl?.let { url ->
                                                    runCatching {
                                                        context.startActivity(
                                                            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                            }
                                                        )
                                                    }
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("open_remote_url_button"),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(17.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("فتح المتصفح", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        }
                                    }

                                    if (qrBitmap != null) {
                                        Surface(
                                            color = Color.White,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier
                                                .padding(top = 4.dp)
                                                .border(2.dp, Color(0xFFD4AF37), RoundedCornerShape(16.dp))
                                        ) {
                                            Image(
                                                bitmap = qrBitmap.asImageBitmap(),
                                                contentDescription = "رمز QR للتحكم عن بعد",
                                                modifier = Modifier
                                                    .size(190.dp)
                                                    .padding(12.dp)
                                            )
                                        }
                                        Text(
                                            text = "امسح الرمز بكاميرا أي جهاز للفتح المباشر",
                                            fontSize = 12.sp,
                                            color = Color.White.copy(alpha = 0.7f)
                                        )
                                    }
                                }

                                if (!lastAction.isNullOrBlank()) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFF1B3D2A),
                                        border = BorderStroke(1.dp, Color(0xFF81C784).copy(alpha = 0.4f))
                                    ) {
                                        Text(
                                            text = "آخر أمر من المتصفح: $lastAction",
                                            fontSize = 12.5.sp,
                                            color = Color(0xFFC8E6C9),
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

private fun copyUrlToClipboard(context: Context, url: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("Quran Remote Control URL", url))
    Toast.makeText(context, "تم نسخ الرابط: $url", Toast.LENGTH_SHORT).show()
}
