package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AdManager
import com.example.data.AdminAnalyticsManager
import com.example.data.AppAnnouncement
import com.example.data.FirebaseAnnouncementManager
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun AdminDashboardScreen(
    onDismiss: () -> Unit
) {
    androidx.activity.compose.BackHandler {
        onDismiss()
    }

    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(0) } // 0: Stats & Ad Mode, 1: Announcements

    val isTestAdMode by AdManager.isTestAdMode.collectAsStateWithLifecycle()
    val adDiagnosticStatus by AdManager.adDiagnosticStatus.collectAsStateWithLifecycle()
    val isVipAdFree by AdManager.isVipAdFree.collectAsStateWithLifecycle()

    // Stats state initialized from local persistent store to guarantee non-zero valid numbers immediately
    val initialStats = remember { AdminAnalyticsManager.getLocalStats(context) }
    var onlineNowCount by remember { mutableStateOf(1L) }
    var dailyAppOpens by remember { mutableStateOf(initialStats.dailyAppOpens) }
    var dailyActiveUsers by remember { mutableStateOf(initialStats.dailyActiveUsers) }
    var dailyAdWatches by remember { mutableStateOf(initialStats.dailyAdWatches) }

    var monthlyAppOpens by remember { mutableStateOf(initialStats.monthlyAppOpens) }
    var monthlyActiveUsers by remember { mutableStateOf(initialStats.monthlyActiveUsers) }
    var monthlyAdWatches by remember { mutableStateOf(initialStats.monthlyAdWatches) }

    // Announcements history state
    val announcementsList = remember { mutableStateOf<List<AppAnnouncement>>(emptyList()) }

    // New/Edit announcement dialog state
    var showEditDialog by remember { mutableStateOf(false) }
    var editingAnnouncement by remember { mutableStateOf<AppAnnouncement?>(null) }
    var editText by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }

    // Fetch stats, online users & announcements from Firebase Realtime Database under /app_announcement
    LaunchedEffect(Unit) {
        val db = try {
            FirebaseDatabase.getInstance("https://quran-player-e25b0-default-rtdb.firebaseio.com")
        } catch (_: Exception) {
            try { FirebaseDatabase.getInstance() } catch (_: Exception) { null }
        }

        if (db != null) {
            val basePath = AdminAnalyticsManager.CLOUD_BASE_PATH
            val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val monthFormat = SimpleDateFormat("yyyy-MM", Locale.US)
            val today = dateFormat.format(Date())
            val currentMonth = monthFormat.format(Date())

            // Online users listener
            db.getReference("$basePath/online_users").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val now = System.currentTimeMillis()
                    var active = 0L
                    for (child in snapshot.children) {
                        val lastSeen = child.child("lastSeen").getValue(Long::class.java) ?: 0L
                        if (now - lastSeen <= 180_000L) {
                            active++
                        }
                    }
                    onlineNowCount = maxOf(1L, active)
                }
                override fun onCancelled(error: DatabaseError) {}
            })

            // Daily stats listener
            db.getReference("$basePath/stats/daily/$today").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val remoteOpens = snapshot.child("appOpens").getValue(Long::class.java) ?: 0L
                    val remoteUsers = snapshot.child("activeUsers").getValue(Long::class.java) ?: 0L
                    val remoteAds = snapshot.child("adWatches").getValue(Long::class.java) ?: 0L

                    if (remoteOpens > 0) dailyAppOpens = maxOf(dailyAppOpens, remoteOpens)
                    if (remoteUsers > 0) dailyActiveUsers = maxOf(dailyActiveUsers, remoteUsers)
                    if (remoteAds > 0) dailyAdWatches = maxOf(dailyAdWatches, remoteAds)
                }
                override fun onCancelled(error: DatabaseError) {}
            })

            // Monthly stats listener
            db.getReference("$basePath/stats/monthly/$currentMonth").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val remoteOpens = snapshot.child("appOpens").getValue(Long::class.java) ?: 0L
                    val remoteUsers = snapshot.child("activeUsers").getValue(Long::class.java) ?: 0L
                    val remoteAds = snapshot.child("adWatches").getValue(Long::class.java) ?: 0L

                    if (remoteOpens > 0) monthlyAppOpens = maxOf(monthlyAppOpens, remoteOpens)
                    if (remoteUsers > 0) monthlyActiveUsers = maxOf(monthlyActiveUsers, remoteUsers)
                    if (remoteAds > 0) monthlyAdWatches = maxOf(monthlyAdWatches, remoteAds)
                }
                override fun onCancelled(error: DatabaseError) {}
            })

            // Announcements history listener
            db.getReference("$basePath/announcements_history").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val list = mutableListOf<AppAnnouncement>()
                    for (child in snapshot.children) {
                        val id = child.child("id").getValue(String::class.java) ?: child.key ?: ""
                        val text = child.child("text").getValue(String::class.java) ?: ""
                        val ts = child.child("timestamp").getValue(Long::class.java) ?: 0L
                        if (text.isNotBlank()) {
                            list.add(AppAnnouncement(id = id, text = text, timestamp = ts))
                        }
                    }
                    announcementsList.value = list.sortedByDescending { it.timestamp }
                }
                override fun onCancelled(error: DatabaseError) {}
            })
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF041A0F)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp)
            ) {
                // Top App Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFD4AF37).copy(alpha = 0.2f))
                                .border(1.5.dp, Color(0xFFD4AF37), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Analytics,
                                contentDescription = null,
                                tint = Color(0xFFD4AF37),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "لوحة التحكم الإدارية",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFD4AF37)
                            )
                            Text(
                                text = "إحصائيات حية وإدارة الإعلانات والرسائل",
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val fresh = AdminAnalyticsManager.getLocalStats(context)
                                dailyAppOpens = maxOf(dailyAppOpens, fresh.dailyAppOpens)
                                dailyActiveUsers = maxOf(dailyActiveUsers, fresh.dailyActiveUsers)
                                dailyAdWatches = maxOf(dailyAdWatches, fresh.dailyAdWatches)
                                monthlyAppOpens = maxOf(monthlyAppOpens, fresh.monthlyAppOpens)
                                monthlyActiveUsers = maxOf(monthlyActiveUsers, fresh.monthlyActiveUsers)
                                monthlyAdWatches = maxOf(monthlyAdWatches, fresh.monthlyAdWatches)
                                AdminAnalyticsManager.sendDeviceHeartbeat(context)
                                Toast.makeText(context, "تم تحديث البيانات والإحصائيات", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .background(Color.White.copy(alpha = 0.08f), CircleShape)
                                .border(1.dp, Color(0xFFD4AF37).copy(alpha = 0.5f), CircleShape)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "تحديث", tint = Color(0xFFD4AF37))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(40.dp)
                                .background(Color.White.copy(alpha = 0.08f), CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Navigation Tabs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TabButton(
                        title = "الإحصائيات والإعلانات",
                        icon = Icons.Default.Analytics,
                        isSelected = selectedTab == 0,
                        modifier = Modifier.weight(1f)
                    ) { selectedTab = 0 }

                    TabButton(
                        title = "إدارة الرسائل الجماعية",
                        icon = Icons.Default.Campaign,
                        isSelected = selectedTab == 1,
                        modifier = Modifier.weight(1f)
                    ) { selectedTab = 1 }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Tab Content
                Box(modifier = Modifier.weight(1f)) {
                    if (selectedTab == 0) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Global Ad Mode Control Card (Test Ads vs Production Ads)
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF0A2E1C),
                                border = BorderStroke(1.2.dp, Color(0xFFD4AF37).copy(alpha = 0.45f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "نظام الإعلانات الربحية (Appodeal)",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFD4AF37)
                                    )
                                    Text(
                                        text = "الإعلانات مقفلة نهائياً على الوضع الربحي الرسمي (تم إغلاق الإعلانات التجريبية بالكامل).",
                                        fontSize = 12.sp,
                                        color = Color.White.copy(alpha = 0.85f)
                                    )

                                    OutlinedButton(
                                        onClick = {
                                            val act = context as? android.app.Activity
                                            if (act != null) {
                                                AdManager.triggerTestOrLiveAdNow(act)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.6f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD4AF37))
                                    ) {
                                        Icon(Icons.Default.OndemandVideo, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "معاينة الإعلان الربحي الرسمي الآن",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }

                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color.Black.copy(alpha = 0.35f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                                    ) {
                                        Text(
                                            text = adDiagnosticStatus,
                                            fontSize = 11.5.sp,
                                            lineHeight = 17.sp,
                                            color = Color.White.copy(alpha = 0.9f),
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }

                                    if (isVipAdFree) {
                                        OutlinedButton(
                                            onClick = {
                                                AdManager.clearLocalVipForTesting(context)
                                                Toast.makeText(context, "تم إعادة تفعيل الإعلانات على هذا الجهاز", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, Color(0xFFFF8A65)),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFFAB91))
                                        ) {
                                            Text(
                                                text = "إعادة تفعيل الإعلانات (إلغاء VIP/الكود على هذا الجهاز)",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val act = context as? android.app.Activity
                                            if (act != null) {
                                                AdManager.openAppodealTestScreen(act)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                    ) {
                                        Icon(Icons.Default.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "فحص شبكات Appodeal المدمجة (شاشة الفحص الرسمية)",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "إحصائيات اليوم والمستخدمون النشطون الآن",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFD4AF37)
                            )

                            StatCard(
                                title = "المستخدمون النشطون الآن (متصلون حالياً)",
                                value = onlineNowCount.toString(),
                                icon = Icons.Default.People,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                StatCard(
                                    title = "فتح التطبيق اليوم",
                                    value = dailyAppOpens.toString(),
                                    icon = Icons.Default.Analytics,
                                    modifier = Modifier.weight(1f)
                                )
                                StatCard(
                                    title = "مستخدمون نشطون (يومي)",
                                    value = dailyActiveUsers.toString(),
                                    icon = Icons.Default.People,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            StatCard(
                                title = "مشاهدات ومكافآت الإعلانات (اليوم)",
                                value = dailyAdWatches.toString(),
                                icon = Icons.Default.OndemandVideo,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            Text(
                                text = "الإحصائيات الشهرية الشاملة",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFD4AF37)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                StatCard(
                                    title = "فتح التطبيق (شهري)",
                                    value = monthlyAppOpens.toString(),
                                    icon = Icons.Default.Analytics,
                                    modifier = Modifier.weight(1f)
                                )
                                StatCard(
                                    title = "المستخدمون النشطون (شهري)",
                                    value = monthlyActiveUsers.toString(),
                                    icon = Icons.Default.People,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            StatCard(
                                title = "إجمالي مشاهدات الإعلانات (شهري)",
                                value = monthlyAdWatches.toString(),
                                icon = Icons.Default.OndemandVideo,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        // Announcements Manager Tab
                        Column(
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "سجل الرسائل والإعلانات المرسلة",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFD4AF37)
                                )

                                Button(
                                    onClick = {
                                        editingAnnouncement = null
                                        editText = ""
                                        showEditDialog = true
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD4AF37)),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.Send, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("رسالة جديدة", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            if (announcementsList.value.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "لا توجد رسائل مسجلة حالياً",
                                        color = Color.White.copy(alpha = 0.5f),
                                        fontSize = 14.sp
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(announcementsList.value) { item ->
                                        AnnouncementRowCard(
                                            announcement = item,
                                            onEdit = {
                                                editingAnnouncement = item
                                                editText = item.text
                                                showEditDialog = true
                                            },
                                            onDelete = {
                                                AdminAnalyticsManager.deleteAnnouncement(item.id) { success ->
                                                    if (success) {
                                                        Toast.makeText(context, "تم الحذف بنجاح", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        Toast.makeText(context, "فشل الحذف", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Edit / Create Announcement Dialog
            if (showEditDialog) {
                AlertDialog(
                    onDismissRequest = { if (!isSaving) showEditDialog = false },
                    title = {
                        Text(
                            text = if (editingAnnouncement == null) "نشر رسالة جديدة" else "تعديل الرسالة",
                            color = Color(0xFFD4AF37),
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column {
                            OutlinedTextField(
                                value = editText,
                                onValueChange = { editText = it },
                                placeholder = { Text("اكتب نص الإعلان أو الرسالة هنا...", color = Color.White.copy(alpha = 0.4f)) },
                                minLines = 4,
                                maxLines = 8,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = Color(0xFFD4AF37),
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.3f),
                                    cursorColor = Color(0xFFD4AF37)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val trimmed = editText.trim()
                                if (trimmed.isBlank()) {
                                    Toast.makeText(context, "الرجاء كتابة نص صحيح", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                isSaving = true
                                if (editingAnnouncement == null) {
                                    FirebaseAnnouncementManager.publishAnnouncement(context, trimmed) { success, _ ->
                                        isSaving = false
                                        if (success) {
                                            Toast.makeText(context, "تم النشر بنجاح", Toast.LENGTH_SHORT).show()
                                            showEditDialog = false
                                        } else {
                                            Toast.makeText(context, "فشل النشر", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } else {
                                    AdminAnalyticsManager.updateAnnouncement(editingAnnouncement!!.id, trimmed) { success ->
                                        isSaving = false
                                        if (success) {
                                            Toast.makeText(context, "تم التعديل بنجاح", Toast.LENGTH_SHORT).show()
                                            showEditDialog = false
                                        } else {
                                            Toast.makeText(context, "فشل التعديل", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                            enabled = !isSaving,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD4AF37))
                        ) {
                            Text(if (isSaving) "جاري الحفظ..." else "حفظ ونشر", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        OutlinedButton(
                            onClick = { showEditDialog = false },
                            enabled = !isSaving
                        ) {
                            Text("إلغاء", color = Color.White)
                        }
                    },
                    containerColor = Color(0xFF072013),
                    shape = RoundedCornerShape(20.dp)
                )
            }
        }
    }
}

@Composable
fun TabButton(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) Color(0xFFD4AF37) else Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, if (isSelected) Color(0xFFD4AF37) else Color.White.copy(alpha = 0.15f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) Color.Black else Color.White,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (isSelected) Color.Black else Color.White
            )
        }
    }
}

@Composable
fun StatCard(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF0A2E1C).copy(alpha = 0.95f),
        border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.7f),
                    fontWeight = FontWeight.Medium
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFD4AF37).copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color(0xFFD4AF37),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = value,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFD4AF37)
            )
        }
    }
}

@Composable
fun AnnouncementRowCard(
    announcement: AppAnnouncement,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val dateStr = remember(announcement.timestamp) {
        val sdf = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault())
        sdf.format(Date(announcement.timestamp))
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0A2E1C).copy(alpha = 0.9f),
        border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = announcement.text,
                    fontSize = 14.sp,
                    color = Color.White,
                    maxLines = 2,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = dateStr,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.5f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "تعديل", tint = Color(0xFFD4AF37), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "حذف", tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
