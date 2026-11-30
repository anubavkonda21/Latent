package com.example.latent.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
        mySessions.sumOf { (it.durationSeconds / 60).coerceAtLeast(1) }
    }
    val liveHeatmap = remember(mySessions) {
        viewModel.repository.computeHeatmapHours(mySessions)
    }
    val streakWeeks = remember(mySessions) {
        viewModel.repository.computeWeeklyStreak(mySessions)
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
                                Text(
                                    text = "@${persisted.userHandle}",
                                    fontFamily = InstrumentSans,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 17.sp,
                                    color = LatentColors.Paper,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${mySessions.size} SESSIONS · ${Formatters.formatHoursMinutes(totalUserMinutes).uppercase()}",
                                    style = LatentText.MonoLabel,
                                    color = LatentColors.Text3,
                                )
                            }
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
                                        text = "${streakWeeks}w",
                                        style = LatentText.MonoLabel,
                                        color = LatentColors.Paper,
                                    )
                                }
                            }
                        }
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

                    HistoryGrid(
                        sessions = filtered,
                        onClickSession = { viewModel.openStudio(it) },
                    )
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

    val totalMin = filtered.sumOf { (it.durationSeconds / 60).coerceAtLeast(1) }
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
            val mins = (s.durationSeconds / 60f).coerceAtLeast(1f)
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column {
                        Text("TOTAL ${timeframe.label.uppercase()}", style = LatentText.MonoLabel, color = LatentColors.Text3)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = Formatters.formatHoursMinutes(totalMin),
                            fontFamily = GambarinoSerif,
                            fontSize = 44.sp,
                            color = LatentColors.Paper,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("SESSIONS", style = LatentText.MonoLabel, color = LatentColors.Text3)
                        Spacer(Modifier.height(4.dp))
                        Text("$sessCount", fontFamily = GambarinoSerif, fontSize = 28.sp, color = LatentColors.Paper)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("DAILY AVG", style = LatentText.MonoLabel, color = LatentColors.Text3)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = Formatters.formatHoursMinutes(avgMin),
                            fontFamily = GambarinoSerif,
                            fontSize = 28.sp,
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
                            text = "9 weeks of effort",
                            fontFamily = GambarinoSerif,
                            fontSize = 22.sp,
                            color = LatentColors.Paper,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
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
                                text = "$streakWeeks week streak",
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
                    text = "Streak rule: 25 minutes a day, 3 days a week",
                    fontSize = 12.sp,
                    color = LatentColors.Text3,
                )

                Spacer(Modifier.height(16.dp))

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

                val weeks = heatmapHours.chunked(7)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    weeks.forEach { weekRow ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            weekRow.forEach { hrs ->
                                val cellColor = when {
                                    hrs <= 0f -> LatentColors.Heat0
                                    hrs < 1.0f -> LatentColors.Heat1
                                    hrs < 2.0f -> LatentColors.Heat2
                                    hrs < 3.0f -> LatentColors.Heat3
                                    else -> LatentColors.Heat4
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(cellColor),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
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
                    Text("More", style = LatentText.MonoLabel, color = LatentColors.Text3)
                }
            }
        }
    }
}

@Composable
private fun HistoryGrid(
    sessions: List<FocusSession>,
    onClickSession: (FocusSession) -> Unit,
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
