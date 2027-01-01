package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.example.BuildConfig
import com.example.R
import com.example.utils.PlayStoreUpdateManager
import com.example.utils.UpdateCheckState

@Composable
fun GooglePlayUpdateEffect() {
    val context = LocalContext.current
    val showUpdatePage by PlayStoreUpdateManager.showUpdatePage.collectAsStateWithLifecycle()
    val updateState by PlayStoreUpdateManager.updateState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        PlayStoreUpdateManager.checkForUpdates(context, force = false)
    }

    if (showUpdatePage) {
        UpdateFullScreenPage(
            state = updateState,
            packageName = context.packageName,
            currentVersionName = BuildConfig.VERSION_NAME,
            currentVersionCode = BuildConfig.VERSION_CODE,
            onUpdateNow = { PlayStoreUpdateManager.openAppInPlayStore(context, context.packageName) },
            onCheckAgain = { PlayStoreUpdateManager.checkForUpdates(context, force = true) },
            onDismiss = { PlayStoreUpdateManager.dismissUpdatePage() }
        )
    }
}

@Composable
fun UpdateFullScreenPage(
    state: UpdateCheckState,
    packageName: String,
    currentVersionName: String,
    currentVersionCode: Int,
    onUpdateNow: () -> Unit,
    onCheckAgain: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onDismiss() }

    val gold = Color(0xFFD4AF37)
    val goldLight = Color(0xFFFFDF7A)
    val greenAccent = Color(0xFF81C784)
    val cardBg = Color(0xFF072315)
    val errorRed = Color(0xFFEF5350)

    val isUpdateAvailable = state is UpdateCheckState.UpdateAvailable
    val isChecking = state is UpdateCheckState.Checking
    val isError = state is UpdateCheckState.Error
    val isUpToDate = state is UpdateCheckState.UpToDate

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = modifier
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

                // Top Header matching SettingsFullScreen & MultiRoomScreens
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("update_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = gold
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.update_page_title),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = gold
                        )
                        Text(
                            text = stringResource(R.string.update_page_subtitle),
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
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Spacer(modifier = Modifier.height(8.dp))

                    // Central Status Emblem
                    val emblemBorderColor = when {
                        isUpdateAvailable -> gold
                        isUpToDate -> greenAccent
                        isError -> errorRed
                        else -> gold.copy(alpha = 0.7f)
                    }
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(CircleShape)
                            .background(cardBg)
                            .border(2.dp, emblemBorderColor, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isChecking -> {
                                CircularProgressIndicator(
                                    color = gold,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                            isUpToDate -> {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = stringResource(R.string.update_up_to_date_title),
                                    tint = greenAccent,
                                    modifier = Modifier.size(48.dp)
                                )
                            }
                            isError -> {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = stringResource(R.string.update_error_title),
                                    tint = errorRed,
                                    modifier = Modifier.size(48.dp)
                                )
                            }
                            else -> {
                                Icon(
                                    imageVector = Icons.Default.SystemUpdate,
                                    contentDescription = stringResource(R.string.update_available_title),
                                    tint = gold,
                                    modifier = Modifier.size(48.dp)
                                )
                            }
                        }
                    }

                    // Main Headline & Description
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = when {
                                isUpdateAvailable -> stringResource(R.string.update_available_title)
                                isChecking -> stringResource(R.string.update_checking_title)
                                isUpToDate -> stringResource(R.string.update_up_to_date_title)
                                isError -> stringResource(R.string.update_error_title)
                                else -> stringResource(R.string.update_page_title)
                            },
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                isUpdateAvailable -> goldLight
                                isUpToDate -> greenAccent
                                isError -> errorRed
                                else -> Color.White
                            },
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = when {
                                isUpdateAvailable -> stringResource(R.string.update_available_desc)
                                isChecking -> stringResource(R.string.update_checking_desc)
                                isUpToDate -> stringResource(R.string.update_up_to_date_desc)
                                isError -> state.message
                                else -> stringResource(R.string.update_page_subtitle)
                            },
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                            lineHeight = 22.sp
                        )
                    }

                    // Version & Package Info Card
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = cardBg,
                        border = BorderStroke(
                            1.2.dp,
                            if (isUpdateAvailable) gold.copy(alpha = 0.65f)
                            else if (isUpToDate) greenAccent.copy(alpha = 0.55f)
                            else Color.White.copy(alpha = 0.2f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            UpdateInfoRow(
                                label = "الإصدار الحالي",
                                value = "$currentVersionName ($currentVersionCode)",
                                valueColor = Color.White
                            )

                            if (state is UpdateCheckState.UpdateAvailable) {
                                val targetLabel = buildString {
                                    if (!state.latestVersionName.isNullOrBlank()) {
                                        append(state.latestVersionName)
                                    }
                                    if (state.latestVersionCode != null) {
                                        if (isNotEmpty()) append(" ")
                                        append("(${state.latestVersionCode})")
                                    }
                                }.ifBlank { "أحدث إصدار" }

                                UpdateInfoRow(
                                    label = "الإصدار المتوفر على Google Play",
                                    value = targetLabel,
                                    valueColor = greenAccent
                                )
                            }

                            UpdateInfoRow(
                                label = "اسم الحزمة",
                                value = packageName,
                                valueColor = goldLight
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Primary CTA: Update on Google Play (always visible when update available or idle/error)
                    if (!isChecking) {
                        Button(
                            onClick = onUpdateNow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("update_now_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = gold,
                                contentColor = Color.Black
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SystemUpdate,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = Color.Black
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isUpdateAvailable) {
                                    stringResource(R.string.update_now_button)
                                } else {
                                    stringResource(R.string.update_open_store_button)
                                },
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Secondary: Re-check Google Play
                    if (!isChecking) {
                        OutlinedButton(
                            onClick = onCheckAgain,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("update_recheck_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, gold.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = goldLight)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = goldLight
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.update_check_again_button),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Dismiss / Later Button
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("update_later_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White.copy(alpha = 0.06f),
                            contentColor = Color.White.copy(alpha = 0.85f)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f))
                    ) {
                        Text(
                            text = if (isUpdateAvailable) {
                                stringResource(R.string.update_later_button)
                            } else {
                                "إغلاق"
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun UpdateInfoRow(
    label: String,
    value: String,
    valueColor: Color
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.65f)
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}
