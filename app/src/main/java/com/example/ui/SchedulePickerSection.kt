package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.Warning
import com.example.data.QuranCard
import com.example.data.SurahDurationManager
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil

data class ArabicWeekDay(
    val calendarDay: Int,
    val label: String
)

object ScheduleUtils {
    val weekDays: List<ArabicWeekDay> = listOf(
        ArabicWeekDay(Calendar.SATURDAY, "السبت"),
        ArabicWeekDay(Calendar.SUNDAY, "الأحد"),
        ArabicWeekDay(Calendar.MONDAY, "الاثنين"),
        ArabicWeekDay(Calendar.TUESDAY, "الثلاثاء"),
        ArabicWeekDay(Calendar.WEDNESDAY, "الأربعاء"),
        ArabicWeekDay(Calendar.THURSDAY, "الخميس"),
        ArabicWeekDay(Calendar.FRIDAY, "الجمعة")
    )

    val allCalendarDays: Set<Int> = weekDays.map { it.calendarDay }.toSet()

    fun parseDays(scheduledDays: String?): Set<Int> {
        if (scheduledDays.isNullOrBlank()) return emptySet() // empty = every day
        return scheduledDays.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
            .toSet()
    }

    fun serializeDays(days: Set<Int>): String? {
        if (days.isEmpty() || days.size >= 7) return null // null = every day
        return weekDays
            .map { it.calendarDay }
            .filter { it in days }
            .joinToString(",")
    }

    fun matchesDayOfWeek(scheduledDays: String?, currentDayOfWeek: Int): Boolean {
        val parsed = parseDays(scheduledDays)
        return parsed.isEmpty() || currentDayOfWeek in parsed
    }

    fun formatTime(hour: Int, minute: Int, period: String?): String {
        val mStr = String.format(Locale.US, "%02d", minute.coerceIn(0, 59))
        val pLabel = when (period) {
            "صباح" -> "صباحاً"
            "مساء" -> "مساءً"
            else -> period ?: "صباحاً"
        }
        return "$hour:$mStr $pLabel"
    }

    fun formatDaysSummary(scheduledDays: String?): String {
        val parsed = parseDays(scheduledDays)
        if (parsed.isEmpty() || parsed.size >= 7) return "يومياً"
        return weekDays
            .filter { it.calendarDay in parsed }
            .joinToString("، ") { it.label }
    }

    fun formatCardBadge(
        hour: Int?,
        minute: Int,
        period: String?,
        scheduledDays: String?
    ): String? {
        if (hour == null || period.isNullOrBlank()) return null
        val timePart = formatTime(hour, minute, period)
        val daysPart = formatDaysSummary(scheduledDays)
        return "$timePart • $daysPart"
    }

    fun toMinutesOfDay(hour12: Int, minute: Int, period: String?): Int {
        val h = hour12.coerceIn(1, 12)
        val m = minute.coerceIn(0, 59)
        val isEvening = period == "مساء"
        val hour24 = when {
            !isEvening && h == 12 -> 0
            !isEvening -> h
            isEvening && h == 12 -> 12
            else -> h + 12
        }
        return hour24 * 60 + m
    }

    fun minutesOfDayToHour12MinutePeriod(totalMinuteOfDay: Int): Triple<Int, Int, String> {
        val normalized = ((totalMinuteOfDay % 1440) + 1440) % 1440
        val hour24 = normalized / 60
        val minute = normalized % 60
        val period = if (hour24 < 12) "صباح" else "مساء"
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return Triple(hour12, minute, period)
    }

    fun durationMinutesForSchedule(durationMs: Long): Int {
        if (durationMs <= 0L) return 1
        return ceil(durationMs / 60_000.0).toInt().coerceAtLeast(1).coerceAtMost(10_080)
    }

    fun formatEndTime(hour12: Int, minute: Int, period: String?, durationMs: Long): String {
        val startMin = toMinutesOfDay(hour12, minute, period)
        val durMin = durationMinutesForSchedule(durationMs)
        val (endH, endM, endP) = minutesOfDayToHour12MinutePeriod(startMin + durMin)
        return formatTime(endH, endM, endP)
    }

    private fun buildWeeklyIntervals(
        hour12: Int,
        minute: Int,
        period: String?,
        scheduledDays: String?,
        durationMs: Long
    ): List<IntRange> {
        val weekTotalMinutes = 7 * 1440
        val startOfDay = toMinutesOfDay(hour12, minute, period)
        val durMin = durationMinutesForSchedule(durationMs)
        val parsedDays = parseDays(scheduledDays)
        val activeDays = if (parsedDays.isEmpty()) (1..7).toList() else parsedDays.toList()

        val intervals = mutableListOf<IntRange>()
        for (calDay in activeDays) {
            val dayOffset = (calDay - 1).coerceIn(0, 6) * 1440
            val absStart = dayOffset + startOfDay
            val absEnd = absStart + durMin
            if (absEnd <= weekTotalMinutes) {
                intervals.add(absStart until absEnd)
            } else {
                intervals.add(absStart until weekTotalMinutes)
                val wrappedEnd = (absEnd - weekTotalMinutes).coerceAtMost(weekTotalMinutes)
                if (wrappedEnd > 0) {
                    intervals.add(0 until wrappedEnd)
                }
            }
        }
        return intervals
    }

    private fun intervalsOverlap(a: List<IntRange>, b: List<IntRange>): Boolean {
        for (r1 in a) {
            for (r2 in b) {
                if (r1.first <= r2.last && r2.first <= r1.last) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Checks if scheduling a card at [candidateHour]:[candidateMinute] [candidatePeriod] on [candidateDays]
     * with audio length [candidateDurationMs] overlaps any other scheduled card in [existingCards].
     * Returns details of the first conflicting card, or null if no overlap exists.
     */
    fun findScheduleOverlap(
        editingCardId: Int?,
        candidateHour: Int,
        candidateMinute: Int,
        candidatePeriod: String,
        candidateDays: String?,
        candidateDurationMs: Long,
        existingCards: List<QuranCard>
    ): ScheduleOverlapResult? {
        val candidateIntervals = buildWeeklyIntervals(
            candidateHour,
            candidateMinute,
            candidatePeriod,
            candidateDays,
            candidateDurationMs
        )
        for (existing in existingCards) {
            if (editingCardId != null && existing.id == editingCardId) continue
            val existingHour = existing.scheduledHour ?: continue
            val existingPeriod = existing.scheduledPeriod?.takeIf { it.isNotBlank() } ?: continue

            val existingIntervals = buildWeeklyIntervals(
                existingHour,
                existing.scheduledMinute,
                existingPeriod,
                existing.scheduledDays,
                existing.durationMs
            )

            if (intervalsOverlap(candidateIntervals, existingIntervals)) {
                val startStr = formatTime(existingHour, existing.scheduledMinute, existingPeriod)
                val endStr = formatEndTime(existingHour, existing.scheduledMinute, existingPeriod, existing.durationMs)
                val durStr = SurahDurationManager.formatDurationExact(existing.durationMs)
                return ScheduleOverlapResult(
                    conflictingCard = existing,
                    existingStartFormatted = startStr,
                    existingEndFormatted = endStr,
                    existingDurationFormatted = durStr
                )
            }
        }
        return null
    }
}

data class ScheduleOverlapResult(
    val conflictingCard: QuranCard,
    val existingStartFormatted: String,
    val existingEndFormatted: String,
    val existingDurationFormatted: String
)

/**
 * Polished Emerald-and-Gold Schedule Picker supporting:
 * - Exact Hour (1..12) and Exact Minute (00..59) via stepper buttons, fine slider, and quick minute chips (:00, :15, :30, :45)
 * - Morning (صباح) / Evening (مساء) pill selector
 * - Multi-select Days of the Week (السبت..الجمعة) + "كل يوم" & "الجمعة فقط" shortcuts
 */
@Composable
fun SchedulePickerSection(
    selectedHour: Int,
    onHourChange: (Int) -> Unit,
    selectedMinute: Int,
    onMinuteChange: (Int) -> Unit,
    selectedPeriod: String,
    onPeriodChange: (String) -> Unit,
    selectedDays: Set<Int>, // empty set = every day
    onDaysChange: (Set<Int>) -> Unit,
    candidateDurationMs: Long = 0L,
    overlapResult: ScheduleOverlapResult? = null
) {
    val gold = Color(0xFFD4AF37)
    val goldLight = Color(0xFFFFDF7A)
    val deepPanel = Color(0xFF061E12)
    val cardGlass = Color.White.copy(alpha = 0.06f)

    val isEveryDay = selectedDays.isEmpty() || selectedDays.size == 7

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = deepPanel,
        border = BorderStroke(1.dp, gold.copy(alpha = 0.38f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Digital Time Stepper Header (LTR for natural HH : MM reading)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, gold.copy(alpha = 0.3f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF0E3B24),
                                    Color(0xFF072315)
                                )
                            )
                        )
                        .padding(vertical = 12.dp, horizontal = 10.dp)
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Hour Stepper Column
                            TimeNumberStepper(
                                label = "الساعة",
                                valueText = String.format(Locale.US, "%02d", selectedHour),
                                onIncrement = {
                                    onHourChange(if (selectedHour >= 12) 1 else selectedHour + 1)
                                },
                                onDecrement = {
                                    onHourChange(if (selectedHour <= 1) 12 else selectedHour - 1)
                                },
                                incTag = "schedule_hour_inc",
                                decTag = "schedule_hour_dec"
                            )

                            Text(
                                text = ":",
                                fontSize = 34.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = goldLight,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )

                            // Minute Stepper Column
                            TimeNumberStepper(
                                label = "الدقيقة",
                                valueText = String.format(Locale.US, "%02d", selectedMinute),
                                onIncrement = {
                                    onMinuteChange(if (selectedMinute >= 59) 0 else selectedMinute + 1)
                                },
                                onDecrement = {
                                    onMinuteChange(if (selectedMinute <= 0) 59 else selectedMinute - 1)
                                },
                                incTag = "schedule_minute_inc",
                                decTag = "schedule_minute_dec"
                            )
                        }
                    }
                }
            }

            // 2. Quick Minute Presets (:00, :15, :30, :45) + Fine Minute Slider (0..59 for exact minute like :31)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AccessTime,
                            contentDescription = null,
                            tint = gold,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "اختيار الدقائق بدقة (00 - 59)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = goldLight
                        )
                    }
                    Text(
                        text = String.format(Locale.US, ":%02d", selectedMinute),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }

                // Quick quarter-hour chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0, 15, 30, 45).forEach { presetMin ->
                        val isPresetSelected = selectedMinute == presetMin
                        val bgColor by animateColorAsState(
                            if (isPresetSelected) gold else cardGlass,
                            label = "presetMinBg"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(bgColor)
                                .border(
                                    width = 1.dp,
                                    color = if (isPresetSelected) goldLight else Color.White.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onMinuteChange(presetMin) }
                                .testTag("minute_preset_$presetMin"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = String.format(Locale.US, ":%02d", presetMin),
                                fontSize = 13.sp,
                                fontWeight = if (isPresetSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isPresetSelected) Color.Black else Color.White
                            )
                        }
                    }
                }

                // Fine precision slider for ANY minute (e.g., 31, 42, 58)
                Slider(
                    value = selectedMinute.toFloat(),
                    onValueChange = { onMinuteChange(it.toInt().coerceIn(0, 59)) },
                    valueRange = 0f..59f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .testTag("schedule_minute_slider"),
                    colors = SliderDefaults.colors(
                        thumbColor = goldLight,
                        activeTrackColor = gold,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    )
                )
            }

            // 3. Period Selector (صباح / مساء) with Sun & Moon Icons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf(
                    Triple("صباح", "صباحاً", Icons.Default.WbSunny),
                    Triple("مساء", "مساءً", Icons.Default.NightsStay)
                ).forEach { (value, display, icon) ->
                    val isSelected = selectedPeriod == value
                    val bg by animateColorAsState(
                        if (isSelected) gold else cardGlass,
                        label = "periodBg"
                    )
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPeriodChange(value) }
                            .testTag("period_$value"),
                        shape = RoundedCornerShape(12.dp),
                        color = bg,
                        border = BorderStroke(
                            width = if (isSelected) 1.4.dp else 1.dp,
                            color = if (isSelected) goldLight else Color.White.copy(alpha = 0.18f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (isSelected) Color.Black else goldLight,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = display,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) Color.Black else Color.White
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

            // 4. Days of Week Multi-Selector
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = gold,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "أيام التشغيل",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = goldLight
                        )
                    }

                    // Quick toggles: Every Day / Friday Only
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        QuickDayChip(
                            label = "كل يوم",
                            selected = isEveryDay,
                            onClick = { onDaysChange(emptySet()) },
                            tag = "days_preset_everyday"
                        )
                        QuickDayChip(
                            label = "الجمعة فقط",
                            selected = selectedDays == setOf(Calendar.FRIDAY),
                            onClick = { onDaysChange(setOf(Calendar.FRIDAY)) },
                            tag = "days_preset_friday"
                        )
                    }
                }

                // Row 1: Sat, Sun, Mon, Tue
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ScheduleUtils.weekDays.take(4).forEach { day ->
                        val isDaySelected = !isEveryDay && day.calendarDay in selectedDays
                        DayPillButton(
                            label = day.label,
                            isSelected = isDaySelected,
                            isEveryDayMode = isEveryDay,
                            onClick = {
                                val next = if (isEveryDay) {
                                    // Transition from "Every day" to specifically selecting this day
                                    setOf(day.calendarDay)
                                } else if (day.calendarDay in selectedDays) {
                                    val removed = selectedDays - day.calendarDay
                                    // If user unchecks the last selected day, revert cleanly to every day
                                    removed
                                } else {
                                    val added = selectedDays + day.calendarDay
                                    if (added.size >= 7) emptySet() else added
                                }
                                onDaysChange(next)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("day_pill_${day.calendarDay}")
                        )
                    }
                }

                // Row 2: Wed, Thu, Fri
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ScheduleUtils.weekDays.drop(4).forEach { day ->
                        val isDaySelected = !isEveryDay && day.calendarDay in selectedDays
                        DayPillButton(
                            label = day.label,
                            isSelected = isDaySelected,
                            isEveryDayMode = isEveryDay,
                            onClick = {
                                val next = if (isEveryDay) {
                                    setOf(day.calendarDay)
                                } else if (day.calendarDay in selectedDays) {
                                    selectedDays - day.calendarDay
                                } else {
                                    val added = selectedDays + day.calendarDay
                                    if (added.size >= 7) emptySet() else added
                                }
                                onDaysChange(next)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("day_pill_${day.calendarDay}")
                        )
                    }
                }
            }

            // 5. Live Formatted Schedule Summary Badge & Overlap Warning
            val serialized = ScheduleUtils.serializeDays(selectedDays)
            val timeSummary = ScheduleUtils.formatTime(selectedHour, selectedMinute, selectedPeriod)
            val daysSummary = ScheduleUtils.formatDaysSummary(serialized)
            val endTimeSummary = if (candidateDurationMs > 0L) {
                ScheduleUtils.formatEndTime(selectedHour, selectedMinute, selectedPeriod, candidateDurationMs)
            } else {
                null
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = gold.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, gold.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "التشغيل التلقائي: الساعة $timeSummary • $daysSummary",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = goldLight,
                        textAlign = TextAlign.Center
                    )
                    if (endTimeSummary != null) {
                        Text(
                            text = "ينتهي التشغيل الساعة: $endTimeSummary",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            if (overlapResult != null) {
                val warnBg = Color(0xFF3E1212)
                val warnBorder = Color(0xFFFF6B6B)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("schedule_overlap_warning"),
                    shape = RoundedCornerShape(12.dp),
                    color = warnBg,
                    border = BorderStroke(1.2.dp, warnBorder.copy(alpha = 0.85f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "تحذير تداخل الموعد",
                            tint = Color(0xFFFF8A80),
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "يوجد تداخل في الموعد مع «${overlapResult.conflictingCard.title}»",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFCDD2)
                            )
                            val durNote = if (overlapResult.existingDurationFormatted.isNotEmpty()) {
                                " (${overlapResult.existingDurationFormatted})"
                            } else ""
                            Text(
                                text = "تعمل من ${overlapResult.existingStartFormatted} إلى ${overlapResult.existingEndFormatted}$durNote. اختر وقتاً أو أياماً مختلفة.",
                                fontSize = 11.5.sp,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeNumberStepper(
    label: String,
    valueText: String,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    incTag: String,
    decTag: String
) {
    val gold = Color(0xFFD4AF37)
    val goldLight = Color(0xFFFFDF7A)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = Color.White.copy(alpha = 0.72f),
            fontWeight = FontWeight.Medium
        )
        IconButton(
            onClick = onIncrement,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(gold.copy(alpha = 0.18f))
                .border(1.dp, gold.copy(alpha = 0.5f), CircleShape)
                .testTag(incTag)
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "زيادة $label",
                tint = goldLight,
                modifier = Modifier.size(20.dp)
            )
        }

        Box(
            modifier = Modifier
                .width(74.dp)
                .height(50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF05180E))
                .border(1.2.dp, gold.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = valueText,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                color = goldLight
            )
        }

        IconButton(
            onClick = onDecrement,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                .testTag(decTag)
        ) {
            Icon(
                imageVector = Icons.Default.Remove,
                contentDescription = "إنقاص $label",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun QuickDayChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    val gold = Color(0xFFD4AF37)
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) gold.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.06f),
        border = BorderStroke(
            1.dp,
            if (selected) gold else Color.White.copy(alpha = 0.18f)
        )
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color(0xFFFFDF7A) else Color.White.copy(alpha = 0.78f),
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun DayPillButton(
    label: String,
    isSelected: Boolean,
    isEveryDayMode: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gold = Color(0xFFD4AF37)
    val bgColor by animateColorAsState(
        when {
            isSelected -> gold
            isEveryDayMode -> Color(0xFF1B5E20).copy(alpha = 0.28f)
            else -> Color.White.copy(alpha = 0.06f)
        },
        label = "dayPillBg"
    )
    val borderColor = when {
        isSelected -> Color(0xFFFFDF7A)
        isEveryDayMode -> Color(0xFF81C784).copy(alpha = 0.45f)
        else -> Color.White.copy(alpha = 0.16f)
    }
    val textColor = when {
        isSelected -> Color.Black
        isEveryDayMode -> Color(0xFFC8E6C9)
        else -> Color.White.copy(alpha = 0.85f)
    }

    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}
