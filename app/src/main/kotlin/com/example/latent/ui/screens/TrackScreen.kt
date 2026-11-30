package com.example.latent.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.latent.camera.VideoExporter
import com.example.latent.model.FocusSession
import com.example.latent.model.SessionVisibility
import com.example.latent.model.StatsTimeframe
import com.example.latent.model.StickerStyle
import com.example.latent.model.TimerOverlayStyle
import com.example.latent.ui.LatentViewModel
import com.example.latent.ui.components.TimelapsePlaybackSurface
import com.example.latent.ui.components.UserAvatarBadge
import com.example.latent.ui.theme.GambarinoSerif
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentText
import com.example.latent.util.Formatters
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import java.util.Calendar

@Composable
fun TrackScreen(
    viewModel: LatentViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val persisted by viewModel.persistedState.collectAsStateWithLifecycle()
    val timeframe by viewModel.selectedTimeframe.collectAsStateWithLifecycle()

    var selectedSubTab by remember { mutableIntStateOf(0) } // 0 = Numbers, 1 = History
    var historyTagFilter by remember { mutableStateOf("All") }

    val mySessions = persisted.sessions
    val totalUserMinutes = remember(mySessions) {
        val totalSec = mySessions.sumOf { it.durationSeconds }
        if (totalSec > 0 && totalSec < 60) 1 else totalSec / 60
    }
    val liveHeatmap = remember(mySessions) {
        viewModel.repository.computeHeatmapHours(mySessions)
    }
    val streakWeeks = remember(mySessions) {
        viewModel.repository.computeDailyStreak(mySessions)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(LatentColors.Bg),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("TRACK YOUR PROOF", style = LatentText.MonoLabel, color = LatentColors.Text3)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (selectedSubTab == 0) "Your numbers" else "Your history",
                        style = LatentText.DisplaySerif,
                        color = LatentColors.Paper,
                    )
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(LatentColors.Surface)
                        .border(1.dp, LatentColors.BorderStrong, CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings and Account",
                        tint = LatentColors.Paper,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        // Subtab toggle: Numbers | History
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(LatentColors.Surface)
                    .border(1.dp, LatentColors.Border, CircleShape)
                    .padding(4.dp),
            ) {
                listOf("Numbers", "History").forEachIndexed { idx, label ->
                    val active = selectedSubTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (active) LatentColors.Paper else Color.Transparent)
                            .clickable { selectedSubTab = idx }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = if (active) LatentColors.Bg else LatentColors.Text2,
                        )
                    }
                }
            }
        }

        if (selectedSubTab == 0) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatsTimeframe.entries.forEach { tf ->
                        val active = tf == timeframe
                        Surface(
                            shape = CircleShape,
                            color = if (active) LatentColors.Control else Color.Transparent,
                            modifier = Modifier
                                .border(
                                    1.dp,
                                    if (active) LatentColors.Accent else LatentColors.Border,
                                    CircleShape,
                                )
                                .clickable { viewModel.setTimeframe(tf) },
                        ) {
                            Text(
                                text = tf.label,
                                fontFamily = InstrumentSans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = if (active) LatentColors.Accent else LatentColors.Text2,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }

            item {
                NumbersAnalyticsPanel(
                    timeframe = timeframe,
                    mySessions = mySessions,
                    heatmapHours = liveHeatmap,
                    streakWeeks = streakWeeks,
                )
            }
        } else {
            item {
                val filtered = if (historyTagFilter == "All") mySessions else mySessions.filter { it.tag == historyTagFilter }
                var showEditHandleDialog by remember { mutableStateOf(false) }
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = LatentColors.Surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, LatentColors.Border, RoundedCornerShape(24.dp)),
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            UserAvatarBadge(
                                handle = persisted.userHandle,
                                colorHex = persisted.userAvatarColorHex,
                                size = 48.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.clickable { showEditHandleDialog = true },
                                ) {
                                    Text(
                                        text = "@${persisted.userHandle}",
                                        fontFamily = InstrumentSans,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 17.sp,
                                        color = LatentColors.Paper,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit handle",
                                        tint = LatentColors.Accent,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${mySessions.size} SESSIONS · ${Formatters.formatHoursMinutes(totalUserMinutes).uppercase()}",
                                    style = LatentText.MonoLabel,
                                    color = LatentColors.Text3,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = CircleShape,
                                color = LatentColors.Control,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.LocalFireDepartment,
                                        contentDescription = null,
                                        tint = if (streakWeeks > 0) LatentColors.Accent else LatentColors.Text3,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = "${streakWeeks}d",
                                        style = LatentText.MonoLabel,
                                        color = LatentColors.Paper,
                                    )
                                }
                            }
                        }
                    }

                    if (showEditHandleDialog) {
                        EditUniqueHandleDialog(
                            currentHandle = persisted.userHandle,
                            normalizeHandle = { viewModel.repository.normalizeHandle(it) },
                            onGenerateRandom = { viewModel.repository.generateUniqueHandle() },
                            onClaimHandle = { viewModel.repository.claimUniqueHandle(it) },
                            onDismiss = { showEditHandleDialog = false },
                        )
                    }

                    val usedTags = listOf("All") + mySessions.map { it.tag }.distinct()
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        usedTags.forEach { t ->
                            val active = historyTagFilter == t
                            Surface(
                                shape = CircleShape,
                                color = if (active) LatentColors.Paper else LatentColors.Surface,
                                modifier = Modifier
                                    .border(1.dp, if (active) LatentColors.Paper else LatentColors.Border, CircleShape)
                                    .clickable { historyTagFilter = t },
                            ) {
                                Text(
                                    text = t,
                                    fontFamily = InstrumentSans,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = if (active) LatentColors.Bg else LatentColors.Text2,
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    var deleteHistoryTarget by remember { mutableStateOf<FocusSession?>(null) }
                    var viewHistoryTarget by remember { mutableStateOf<FocusSession?>(null) }

                    HistoryGrid(
                        sessions = filtered,
                        onClickSession = { viewHistoryTarget = it },
                        onDeleteSession = { deleteHistoryTarget = it },
                    )

                    viewHistoryTarget?.let { target ->
                        HistoryVideoViewerDialog(
                            session = target,
                            onDelete = {
                                viewHistoryTarget = null
                                deleteHistoryTarget = target
                            },
                            onDismiss = { viewHistoryTarget = null },
                        )
                    }

                    deleteHistoryTarget?.let { target ->
                        AlertDialog(
                            onDismissRequest = { deleteHistoryTarget = null },
                            containerColor = LatentColors.Surface,
                            titleContentColor = LatentColors.Paper,
                            textContentColor = LatentColors.Text2,
                            title = { Text("Delete video?", fontFamily = GambarinoSerif, fontSize = 22.sp) },
                            text = {
                                Text(
                                    "This will permanently delete this ${target.tag} session (${Formatters.formatHoursMinutes((target.durationSeconds / 60).coerceAtLeast(1))}) from your history.",
                                    fontSize = 14.sp,
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    viewModel.repository.deleteSession(target)
                                    deleteHistoryTarget = null
                                }) {
                                    Text("Delete", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold)
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { deleteHistoryTarget = null }) {
                                    Text("Cancel", color = LatentColors.Paper)
                                }
                            },
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun NumbersAnalyticsPanel(
    timeframe: StatsTimeframe,
    mySessions: List<FocusSession>,
    heatmapHours: List<Float>,
    streakWeeks: Int,
) {
    val filtered = remember(mySessions, timeframe) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val cutoff = when (timeframe) {
            StatsTimeframe.DAY -> cal.timeInMillis
            StatsTimeframe.WEEK -> {
                cal.set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
                cal.timeInMillis
            }
            StatsTimeframe.MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.timeInMillis
            }
            StatsTimeframe.ALL_TIME -> 0L
        }
        mySessions.filter { it.startedAtMillis >= cutoff }
    }

    val totalSeconds = filtered.sumOf { it.durationSeconds }
    val totalMin = if (totalSeconds > 0 && totalSeconds < 60) 1 else totalSeconds / 60
    val sessCount = filtered.size
    val activeDays = filtered.map {
        val c = Calendar.getInstance().apply { timeInMillis = it.startedAtMillis }
        c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    }.distinct().size.coerceAtLeast(1)
    val avgMin = if (sessCount == 0) 0 else totalMin / activeDays

    // Current week daily stacked slices (Sun..Sat) from user's real sessions
    val weekSessions = remember(mySessions) {
        val weekCal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        mySessions.filter { it.startedAtMillis >= weekCal.timeInMillis }
    }

    val daySlices = remember(weekSessions) {
        val buckets = List(7) { linkedMapOf<String, Pair<Float, Long>>() }
        weekSessions.forEach { s ->
            val cal = Calendar.getInstance().apply { timeInMillis = s.startedAtMillis }
            val dayIdx = (cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)
            val mins = (s.durationSeconds / 60f).coerceAtLeast(0.1f)
            val prev = buckets[dayIdx][s.tag]
            buckets[dayIdx][s.tag] = ((prev?.first ?: 0f) + mins) to s.tagColorHex
        }
        buckets.map { m -> m.entries.map { Triple(it.key, it.value.first, it.value.second) } }
    }

    val legendTags = remember(weekSessions) {
        weekSessions.associate { it.tag to it.tagColorHex }
    }
    val maxDayTotal = daySlices
        .maxOfOrNull { day -> day.sumOf { it.second.toDouble() }.toFloat() }
        ?.coerceAtLeast(1f) ?: 1f

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = LatentColors.Surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(28.dp)),
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("TOTAL ${timeframe.label.uppercase()}", style = LatentText.MonoLabel, color = LatentColors.Text3)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = Formatters.formatHoursMinutes(totalMin),
                            fontFamily = GambarinoSerif,
                            fontSize = 36.sp,
                            color = LatentColors.Paper,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("SESSIONS", style = LatentText.MonoLabel, color = LatentColors.Text3)
                        Spacer(Modifier.height(4.dp))
                        Text("$sessCount", fontFamily = GambarinoSerif, fontSize = 26.sp, color = LatentColors.Paper)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("DAILY AVG", style = LatentText.MonoLabel, color = LatentColors.Text3)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = Formatters.formatHoursMinutes(avgMin),
                            fontFamily = GambarinoSerif,
                            fontSize = 26.sp,
                            color = LatentColors.Accent,
                        )
                    }
                }

                Spacer(Modifier.height(22.dp))

                if (weekSessions.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(LatentColors.Control.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No sessions logged this week yet.\nTap Record to start your first timelapse.",
                            fontSize = 13.sp,
                            color = LatentColors.Text3,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        daySlices.forEach { slices ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                verticalArrangement = Arrangement.Bottom,
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    slices.asReversed().forEach { (_, mins, colorHex) ->
                                        val heightFrac = (mins / maxDayTotal).coerceIn(0.06f, 1f)
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height((140f * heightFrac).dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color(colorHex)),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        listOf("S", "M", "T", "W", "T", "F", "S").forEach { d ->
                            Text(
                                text = d,
                                style = LatentText.MonoLabel,
                                color = LatentColors.Text3,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    if (legendTags.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            legendTags.forEach { (tag, colorHex) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(Color(colorHex))
                                    )
                                    Text(tag, fontSize = 12.sp, color = LatentColors.Text2)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 9-Week Heatmap Calendar + Streak Card
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = LatentColors.Surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, LatentColors.Border, RoundedCornerShape(28.dp)),
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("CONSISTENCY HEATMAP", style = LatentText.MonoLabel, color = LatentColors.Text3)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Monthly effort",
                            fontFamily = GambarinoSerif,
                            fontSize = 22.sp,
                            color = LatentColors.Paper,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Surface(
                        shape = CircleShape,
                        color = LatentColors.Control,
                        modifier = Modifier.border(1.dp, LatentColors.BorderStrong, CircleShape),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocalFireDepartment,
                                contentDescription = null,
                                tint = if (streakWeeks > 0) LatentColors.Accent else LatentColors.Text3,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "$streakWeeks day streak",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = LatentColors.Paper,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Streak rule: Focus every day to keep your streak alive",
                    fontSize = 12.sp,
                    color = LatentColors.Text3,
                )

                Spacer(Modifier.height(14.dp))

                val todayDate = LocalDate.now()
                val currentMonth = YearMonth.from(todayDate)
                var displayedMonth by remember { mutableStateOf(currentMonth) }
                var selectedDate by remember { mutableStateOf<LocalDate?>(todayDate) }
                val daySummaryByDate = remember(mySessions) {
                    val zone = ZoneId.systemDefault()
                    val secs = HashMap<LocalDate, Int>()
                    val counts = HashMap<LocalDate, Int>()
                    mySessions.forEach { s ->
                        val d = Instant.ofEpochMilli(s.startedAtMillis).atZone(zone).toLocalDate()
                        secs[d] = (secs[d] ?: 0) + s.durationSeconds
                        counts[d] = (counts[d] ?: 0) + 1
                    }
                    secs.mapValues { (d, sec) -> sec to (counts[d] ?: 0) }
                }

                val monthLabel = remember(displayedMonth) {
                    val locale = Locale.getDefault()
                    "${displayedMonth.month.getDisplayName(TextStyle.FULL, locale)} ${displayedMonth.year}"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(LatentColors.Control)
                            .clickable { displayedMonth = displayedMonth.minusMonths(1) },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = "Previous month",
                            tint = LatentColors.Paper,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    Text(
                        text = monthLabel,
                        fontFamily = InstrumentSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = LatentColors.Paper,
                    )

                    val canGoNext = displayedMonth.isBefore(currentMonth)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(LatentColors.Control.copy(alpha = if (canGoNext) 1f else 0.4f))
                            .clickable(enabled = canGoNext) { displayedMonth = displayedMonth.plusMonths(1) },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Next month",
                            tint = if (canGoNext) LatentColors.Paper else LatentColors.Text3,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("S", "M", "T", "W", "T", "F", "S").forEach { d ->
                        Text(
                            text = d,
                            style = LatentText.MonoLabel,
                            color = LatentColors.Text3,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))

                val firstDayOffset = displayedMonth.atDay(1).dayOfWeek.value % 7 // 0=Sun..6=Sat
                val daysInMonth = displayedMonth.lengthOfMonth()
                val totalCells = firstDayOffset + daysInMonth
                val rowCount = (totalCells + 6) / 7

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (rowIdx in 0 until rowCount) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (colIdx in 0 until 7) {
                                val cellIndex = rowIdx * 7 + colIdx
                                val dayNum = cellIndex - firstDayOffset + 1
                                if (dayNum !in 1..daysInMonth) {
                                    Spacer(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f),
                                    )
                                } else {
                                    val cellDate = displayedMonth.atDay(dayNum)
                                    val daySecs = daySummaryByDate[cellDate]?.first ?: 0
                                    val hrs = daySecs / 3600f
                                    val isToday = cellDate == todayDate
                                    val isSelected = cellDate == selectedDate
                                    val isFuture = cellDate.isAfter(todayDate)
                                    val cellColor = when {
                                        daySecs <= 0 -> LatentColors.Heat0
                                        hrs < (25f / 60f) -> LatentColors.Heat1
                                        hrs < 1.0f -> LatentColors.Heat2
                                        hrs < 2.0f -> LatentColors.Heat3
                                        else -> LatentColors.Heat4
                                    }
                                    val dayTextColor = when {
                                        hrs >= (25f / 60f) -> LatentColors.Bg
                                        isFuture -> LatentColors.Text3.copy(alpha = 0.4f)
                                        isToday || isSelected -> LatentColors.Accent
                                        else -> LatentColors.Text2
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(cellColor)
                                            .then(
                                                when {
                                                    isSelected -> Modifier.border(1.5.dp, LatentColors.Paper, RoundedCornerShape(6.dp))
                                                    isToday -> Modifier.border(1.5.dp, LatentColors.Accent, RoundedCornerShape(6.dp))
                                                    else -> Modifier
                                                }
                                            )
                                            .clickable(enabled = !isFuture) { selectedDate = cellDate },
                                    ) {
                                        Text(
                                            text = dayNum.toString(),
                                            fontSize = 11.sp,
                                            fontWeight = if (isToday || isSelected || daySecs > 0) FontWeight.Bold else FontWeight.Medium,
                                            color = dayTextColor,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                selectedDate?.let { picked ->
                    Spacer(Modifier.height(10.dp))
                    val (secs, count) = daySummaryByDate[picked] ?: (0 to 0)
                    val dateStr = "${picked.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${picked.dayOfMonth}"
                    val summaryText = if (count == 0) {
                        "$dateStr · No focus logged"
                    } else {
                        val mins = if (secs < 60) 1 else secs / 60
                        val sessWord = if (count == 1) "session" else "sessions"
                        "$dateStr · ${Formatters.formatHoursMinutes(mins)} across $count $sessWord"
                    }
                    Text(
                        text = summaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = LatentColors.Accent,
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text("Less", style = LatentText.MonoLabel, color = LatentColors.Text3)
                    listOf(LatentColors.Heat0, LatentColors.Heat1, LatentColors.Heat2, LatentColors.Heat3, LatentColors.Heat4).forEach { c ->
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(c),
                        )
                    }
                    Text("More (2h+)", style = LatentText.MonoLabel, color = LatentColors.Text3)
                }
            }
        }
    }
}

@Composable
private fun HistoryGrid(
    sessions: List<FocusSession>,
    onClickSession: (FocusSession) -> Unit,
    onDeleteSession: (FocusSession) -> Unit,
) {
    if (sessions.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = LatentColors.Surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, LatentColors.Border, RoundedCornerShape(20.dp)),
        ) {
            Text(
                text = "Your canvas is blank.\nRecord your first focus timelapse to see it here!",
                fontSize = 14.sp,
                color = LatentColors.Text2,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(28.dp),
            )
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        sessions.chunked(3).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { session ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(9f / 14f)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, LatentColors.Border, RoundedCornerShape(14.dp))
                            .clickable { onClickSession(session) },
                    ) {
                        TimelapsePlaybackSurface(
                            session = session,
                            stickerStyle = StickerStyle.NONE,
                            timerOverlayStyle = TimerOverlayStyle.NONE,
                            isPlaying = false,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC2B1616))
                                .clickable { onDeleteSession(session) },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete video",
                                tint = Color(0xFFFF6B6B),
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        if (session.visibility == SessionVisibility.PRIVATE) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Private",
                                tint = LatentColors.Paper.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(14.dp),
                            )
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp),
                        ) {
                            Text(
                                text = Formatters.formatHoursMinutes((session.durationSeconds / 60).coerceAtLeast(1)),
                                fontFamily = GambarinoSerif,
                                fontSize = 18.sp,
                                color = LatentColors.Paper,
                            )
                            Text(
                                text = session.tag,
                                fontSize = 11.sp,
                                color = LatentColors.Text2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                repeat(3 - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun HistoryVideoViewerDialog(
    session: FocusSession,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isPlaying by remember { mutableStateOf(true) }
    var isExporting by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(LatentColors.Bg)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(LatentColors.Surface)
                        .clickable { onDismiss() },
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = LatentColors.Paper)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = session.visibility.label.uppercase(),
                        style = LatentText.MonoLabel,
                        color = LatentColors.Text3,
                    )
                    Text(
                        text = "${session.tag} · ${Formatters.formatHoursMinutes((session.durationSeconds / 60).coerceAtLeast(1))}",
                        fontFamily = GambarinoSerif,
                        fontSize = 20.sp,
                        color = LatentColors.Paper,
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF3A1E1E))
                        .clickable { onDelete() },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete video",
                        tint = Color(0xFFFF6B6B),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(9f / 15f)
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(24.dp))
                    .clickable { isPlaying = !isPlaying },
            ) {
                TimelapsePlaybackSurface(
                    session = session,
                    isPlaying = isPlaying,
                    modifier = Modifier.fillMaxSize(),
                )
                if (!isPlaying) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = LatentColors.Paper)
                    }
                }
            }

            if (session.caption.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = session.caption,
                    fontSize = 14.sp,
                    color = LatentColors.Text2,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (isExporting) return@OutlinedButton
                        isExporting = true
                        scope.launch {
                            val res = VideoExporter.exportSessionVideo(
                                context = context,
                                session = session,
                                stickerStyle = session.stickerStyle,
                                timerOverlayStyle = session.timerOverlayStyle,
                                trimStartFrac = session.trimStartFrac,
                                trimEndFrac = session.trimEndFrac,
                                playbackSpeed = session.playbackSpeed,
                                saveToGallery = true,
                            )
                            isExporting = false
                            res.onSuccess {
                                Toast.makeText(context, "Saved to Movies/Latent", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, "Export failed: ${err.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = LatentColors.Accent, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Download, contentDescription = null, tint = LatentColors.Paper, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save MP4", color = LatentColors.Paper, fontWeight = FontWeight.SemiBold)
                    }
                }

                Button(
                    onClick = {
                        if (isExporting) return@Button
                        isExporting = true
                        scope.launch {
                            val res = VideoExporter.exportSessionVideo(
                                context = context,
                                session = session,
                                stickerStyle = session.stickerStyle,
                                timerOverlayStyle = session.timerOverlayStyle,
                                trimStartFrac = session.trimStartFrac,
                                trimEndFrac = session.trimEndFrac,
                                playbackSpeed = session.playbackSpeed,
                                saveToGallery = false,
                            )
                            isExporting = false
                            res.onSuccess { exported ->
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "video/mp4"
                                    putExtra(Intent.EXTRA_STREAM, exported.shareUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Latent timelapse"))
                            }.onFailure { err ->
                                Toast.makeText(context, "Share failed: ${err.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LatentColors.Accent,
                        contentColor = LatentColors.OnAccent,
                    ),
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Icon(Icons.Rounded.IosShare, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share Anywhere", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun EditUniqueHandleDialog(
    currentHandle: String,
    normalizeHandle: (String) -> String,
    onGenerateRandom: suspend () -> String,
    onClaimHandle: suspend (String) -> Result<String>,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(currentHandle) }
    var isGenerating by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LatentColors.Surface,
        titleContentColor = LatentColors.Paper,
        textContentColor = LatentColors.Text2,
        title = {
            Text(
                text = "Your unique handle",
                fontFamily = GambarinoSerif,
                fontSize = 22.sp,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Handles are unique and claimed first-come, first-served.",
                    fontSize = 13.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = {
                            draft = normalizeHandle(it)
                            errorMsg = null
                        },
                        prefix = { Text("@", color = LatentColors.Accent) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LatentColors.Accent,
                            unfocusedBorderColor = LatentColors.BorderStrong,
                            focusedTextColor = LatentColors.Paper,
                            unfocusedTextColor = LatentColors.Paper,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(LatentColors.Control)
                            .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(12.dp))
                            .clickable(enabled = !isGenerating) {
                                isGenerating = true
                                errorMsg = null
                                scope.launch {
                                    draft = onGenerateRandom()
                                    isGenerating = false
                                }
                            },
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = LatentColors.Accent,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Casino,
                                contentDescription = "Generate random handle",
                                tint = LatentColors.Accent,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
                if (errorMsg != null) {
                    Text(
                        text = errorMsg ?: "",
                        fontSize = 12.sp,
                        color = Color(0xFFFF6B6B),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving && draft.length >= 3,
                onClick = {
                    isSaving = true
                    errorMsg = null
                    scope.launch {
                        val res = onClaimHandle(draft)
                        isSaving = false
                        res.onSuccess { onDismiss() }
                            .onFailure { err -> errorMsg = err.message ?: "Handle unavailable" }
                    }
                },
            ) {
                Text(
                    text = if (isSaving) "Saving..." else "Claim handle",
                    color = LatentColors.Accent,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LatentColors.Paper)
            }
        },
    )
}
