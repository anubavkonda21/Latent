package com.example.latent.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.latent.ui.theme.GambarinoSerif
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.latent.camera.TimelapseRenderer
import com.example.latent.camera.VideoExporter
import com.example.latent.model.FocusSession
import com.example.latent.model.SessionVisibility
import com.example.latent.model.StickerStyle
import com.example.latent.model.TimerOverlayStyle
import com.example.latent.ui.LatentViewModel
import com.example.latent.ui.components.LatentStickerOverlay
import com.example.latent.ui.components.TimelapsePlaybackSurface
import com.example.latent.ui.components.TimelapseTimerOverlay
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentText
import com.example.latent.util.Formatters
import kotlinx.coroutines.launch
import java.util.Locale

private enum class StudioTrayTab(val label: String) {
    STICKERS("Stickers"),
    TIMERS("Timers"),
    TRIM("Trim"),
    SPEED("Speed"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditShareStudioScreen(
    session: FocusSession,
    viewModel: LatentViewModel,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val persisted by viewModel.persistedState.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var stickerStyle by remember(session.id) { mutableStateOf(session.stickerStyle) }
    var timerStyle by remember(session.id) { mutableStateOf(session.timerOverlayStyle) }
    var trimStart by remember(session.id) { mutableFloatStateOf(session.trimStartFrac) }
    var trimEnd by remember(session.id) { mutableFloatStateOf(session.trimEndFrac) }
    var speed by remember(session.id) { mutableFloatStateOf(session.playbackSpeed) }
    var selectedVisibilities by remember(session.id) {
        mutableStateOf(
            buildSet {
                val hasGroups = persisted.groups.isNotEmpty() || session.effectiveGroupIds().isNotEmpty()
                if (session.sharesWithFriends() ||
                    (session.visibility == SessionVisibility.GROUP && !hasGroups && persisted.friends.isNotEmpty())
                ) {
                    add(SessionVisibility.FRIENDS)
                }
                if (session.sharesWithGroups() && (hasGroups || persisted.friends.isEmpty())) {
                    add(SessionVisibility.GROUP)
                }
                if (isEmpty()) add(SessionVisibility.PRIVATE)
            }
        )
    }
    var selectedGroupIds by remember(session.id) {
        mutableStateOf(
            session.effectiveGroupIds()
                .ifEmpty {
                    listOfNotNull(
                        persisted.activeGroupId.takeIf { it.isNotBlank() }
                            ?: persisted.groups.firstOrNull()?.id
                    )
                }
                .toSet()
        )
    }
    var caption by remember(session.id) { mutableStateOf(session.caption) }
    var isPlaying by remember { mutableStateOf(true) }
    var playbackProgress by remember { mutableFloatStateOf(0f) }
    var isExporting by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val isLocked = session.isEditLocked

    var stripThumbnails by remember(session.id) { mutableStateOf<List<Bitmap>>(emptyList()) }
    LaunchedEffect(session.id) {
        stripThumbnails = TimelapseRenderer.loadSessionBitmaps(session, targetCount = 8, width = 90, height = 160)
    }

    fun persistEdits(lockAfterSave: Boolean = false) {
        if (isLocked) return
        val shareFriends = SessionVisibility.FRIENDS in selectedVisibilities
        val shareGroup = SessionVisibility.GROUP in selectedVisibilities
        val primaryVis = when {
            shareGroup -> SessionVisibility.GROUP
            shareFriends -> SessionVisibility.FRIENDS
            else -> SessionVisibility.PRIVATE
        }
        val groupIdsToShare = if (shareGroup) {
            selectedGroupIds.ifEmpty {
                listOfNotNull(
                    persisted.activeGroupId.takeIf { it.isNotBlank() }
                        ?: persisted.groups.firstOrNull()?.id
                ).toSet()
            }.toList()
        } else {
            emptyList()
        }
        viewModel.saveStudioEdits(
            sessionId = session.id,
            stickerStyle = stickerStyle,
            timerOverlayStyle = timerStyle,
            trimStartFrac = trimStart,
            trimEndFrac = trimEnd,
            playbackSpeed = speed,
            visibility = primaryVis,
            sharedWithFriends = shareFriends,
            sharedGroupIds = groupIdsToShare,
            caption = caption,
            lockAfterSave = lockAfterSave,
        )
    }


    BackHandler {
        persistEdits(lockAfterSave = true)
        onClose()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LatentColors.Bg),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        persistEdits(lockAfterSave = true)
                        onClose()
                    },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(LatentColors.Surface),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = LatentColors.Paper)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (isLocked) "LOCKED" else "EDIT & SHARE",
                        style = LatentText.MonoLabel,
                        color = if (isLocked) LatentColors.Accent else LatentColors.Text3,
                    )
                    Text(
                        text = if (isLocked) "View or export" else "Post it anywhere",
                        style = LatentText.DisplaySerif.copy(fontSize = 22.sp),
                        color = LatentColors.Paper,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {

    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF3A1E1E))
                            .clickable { showDeleteConfirm = true },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete video",
                            tint = Color(0xFFFF6B6B),
                            modifier = Modifier.size(18.dp),
                        )
                    }


    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(LatentColors.Accent)
                            .clickable {
                                persistEdits(lockAfterSave = true)
                                onClose()
                            },
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = "Done", tint = LatentColors.OnAccent)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 9:16 Live Preview Frame

    Box(
                modifier = Modifier
                    .fillMaxWidth(0.68f)
                    .aspectRatio(9f / 15f)
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(24.dp))
                    .clickable { isPlaying = !isPlaying },
            ) {
                TimelapsePlaybackSurface(
                    session = session,
                    stickerStyle = stickerStyle,
                    timerOverlayStyle = timerStyle,
                    trimStartFrac = trimStart,
                    trimEndFrac = trimEnd,
                    playbackSpeed = speed,
                    isPlaying = isPlaying,
                    onProgressChanged = { playbackProgress = it },
                    modifier = Modifier.fillMaxSize(),
                )

                // Top story progress bar

    Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.25f)),
                ) {

    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(playbackProgress.coerceIn(0.02f, 1f))
                            .background(LatentColors.Paper),
                    )
                }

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

            Spacer(Modifier.height(14.dp))

            if (isLocked) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = LatentColors.Surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, LatentColors.Border, RoundedCornerShape(18.dp)),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = LatentColors.Accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Editing locked",
                                fontFamily = InstrumentSans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = LatentColors.Paper,
                            )
                            Text(
                                text = "Videos can’t be edited again after saving or uploading. You can still export MP4 or delete.",
                                fontSize = 12.sp,
                                color = LatentColors.Text2,
                            )
                        }
                    }
                }
            } else {
                // 4-Tab Edit Tray matching website shared.js
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = LatentColors.Surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, LatentColors.Border, RoundedCornerShape(24.dp)),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.35f))
                            .padding(4.dp),
                    ) {
                        StudioTrayTab.entries.forEachIndexed { idx, tab ->
                            val active = selectedTab == idx

    Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) LatentColors.Control else Color.Transparent)
                                    .clickable { selectedTab = idx }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = tab.label,
                                    fontFamily = InstrumentSans,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = if (active) LatentColors.Paper else LatentColors.Text3,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    when (StudioTrayTab.entries[selectedTab]) {
                        StudioTrayTab.STICKERS -> {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.height(210.dp),
                            ) {
                                items(StickerStyle.entries) { style ->
                                    val active = stickerStyle == style
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.clickable { stickerStyle = style },
                                    ) {

    Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1.55f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(LatentColors.Control)
                                                .border(
                                                    width = if (active) 2.dp else 1.dp,
                                                    color = if (active) LatentColors.Accent else LatentColors.Border,
                                                    shape = RoundedCornerShape(14.dp),
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (style == StickerStyle.NONE) {
                                                Icon(Icons.Rounded.Block, contentDescription = null, tint = LatentColors.Text2, modifier = Modifier.size(20.dp))
                                            } else {
                                                LatentStickerOverlay(
                                                    style = style,
                                                    tag = session.tag,
                                                    durationLabel = Formatters.formatHoursMinutes((session.durationSeconds / 60).coerceAtLeast(1)),
                                                    dateLabel = "SEP 15",
                                                    scale = 0.42f,
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(5.dp))
                                        Text(
                                            text = style.label,
                                            fontSize = 11.sp,
                                            color = if (active) LatentColors.Paper else LatentColors.Text2,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }

                        StudioTrayTab.TIMERS -> {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.height(210.dp),
                            ) {
                                items(TimerOverlayStyle.entries) { style ->
                                    val active = timerStyle == style
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.clickable { timerStyle = style },
                                    ) {

    Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(1.55f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(LatentColors.Control)
                                                .border(
                                                    width = if (active) 2.dp else 1.dp,
                                                    color = if (active) LatentColors.Accent else LatentColors.Border,
                                                    shape = RoundedCornerShape(14.dp),
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (style == TimerOverlayStyle.NONE) {
                                                Icon(Icons.Rounded.Block, contentDescription = null, tint = LatentColors.Text2, modifier = Modifier.size(20.dp))
                                            } else {
                                                TimelapseTimerOverlay(
                                                    style = style,
                                                    session = session,
                                                    progress = 0.36f,
                                                    scale = 0.42f,
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(5.dp))
                                        Text(
                                            text = style.label,
                                            fontSize = 11.sp,
                                            color = if (active) LatentColors.Paper else LatentColors.Text2,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }

                        StudioTrayTab.TRIM -> {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                // Filmstrip preview

    Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(56.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(LatentColors.Control),
                                ) {
                                    Row(modifier = Modifier.fillMaxSize()) {
                                        stripThumbnails.forEach { bmp ->
                                            if (!bmp.isRecycled) {
                                                Image(
                                                    bitmap = bmp.asImageBitmap(),
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .fillMaxHeight(),
                                                )
                                            }
                                        }
                                    }
                                }

                                RangeSlider(
                                    value = trimStart..trimEnd,
                                    onValueChange = { range ->
                                        if (range.endInclusive - range.start >= 0.15f) {
                                            trimStart = range.start
                                            trimEnd = range.endInclusive
                                        }
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = LatentColors.Accent,
                                        activeTrackColor = LatentColors.Accent,
                                        inactiveTrackColor = LatentColors.Control,
                                    ),
                                )

                                val keptSec = ((trimEnd - trimStart) * 10f).toInt().coerceAtLeast(1)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "Keep ${Formatters.formatMs(keptSec)} of 0:10",
                                        style = LatentText.MonoLabel,
                                        color = LatentColors.Paper,
                                    )
                                    Text(
                                        text = "Drag handles to trim",
                                        fontSize = 12.sp,
                                        color = LatentColors.Text3,
                                    )
                                }
                            }
                        }

                        StudioTrayTab.SPEED -> {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text("0.5×", style = LatentText.MonoLabel, color = LatentColors.Text3)
                                    Slider(
                                        value = speed,
                                        onValueChange = { speed = (Math.round(it * 10f) / 10f).coerceIn(0.5f, 3.0f) },
                                        valueRange = 0.5f..3.0f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = LatentColors.Accent,
                                            activeTrackColor = LatentColors.Accent,
                                            inactiveTrackColor = LatentColors.Control,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text("3.0×", style = LatentText.MonoLabel, color = LatentColors.Text3)
                                }

                                val clipSec = (((trimEnd - trimStart) * 10f) / speed).toInt().coerceAtLeast(1)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = LatentColors.Accent, modifier = Modifier.size(16.dp))
                                        Text(
                                            text = "Speed ${"%.1f".format(Locale.US, speed)}×",
                                            style = LatentText.MonoLabel,
                                            color = LatentColors.Paper,
                                        )
                                    }
                                    Text(
                                        text = "Clip ${Formatters.formatMs(clipSec)}",
                                        style = LatentText.MonoLabel,
                                        color = LatentColors.Accent,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }

            if (!isLocked) {
                Spacer(Modifier.height(12.dp))

                // Visibility + Caption
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    placeholder = { Text("Add a note about what you worked on...", color = LatentColors.Text3) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LatentColors.Accent,
                        unfocusedBorderColor = LatentColors.Border,
                        focusedTextColor = LatentColors.Paper,
                        unfocusedTextColor = LatentColors.Paper,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    text = "UPLOAD TO (SELECT ONE OR MORE)",
                    style = LatentText.MonoLabel,
                    color = LatentColors.Text3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SessionVisibility.entries.forEach { vis ->
                        val active = vis in selectedVisibilities
                        Surface(
                            shape = CircleShape,
                            color = if (active) LatentColors.Paper else LatentColors.Surface,
                            modifier = Modifier
                                .weight(1f)
                                .border(1.dp, if (active) LatentColors.Paper else LatentColors.Border, CircleShape)
                                .clickable {
                                    selectedVisibilities = if (vis == SessionVisibility.PRIVATE) {
                                        setOf(SessionVisibility.PRIVATE)
                                    } else {
                                        val next = (selectedVisibilities - SessionVisibility.PRIVATE).toMutableSet()
                                        if (vis in next) next.remove(vis) else next.add(vis)
                                        if (next.isEmpty()) setOf(SessionVisibility.PRIVATE) else next
                                    }
                                    if (SessionVisibility.GROUP in selectedVisibilities && selectedGroupIds.isEmpty() && persisted.groups.isNotEmpty()) {
                                        selectedGroupIds = setOf(
                                            persisted.activeGroupId.takeIf { it.isNotBlank() }
                                                ?: persisted.groups.first().id
                                        )
                                    }
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (active && vis != SessionVisibility.PRIVATE) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = LatentColors.Bg,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    text = vis.label,
                                    fontFamily = InstrumentSans,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = if (active) LatentColors.Bg else LatentColors.Text2,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                if (SessionVisibility.GROUP in selectedVisibilities && persisted.groups.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        persisted.groups.forEach { grp ->
                            val picked = grp.id in selectedGroupIds
                            Surface(
                                shape = CircleShape,
                                color = if (picked) LatentColors.Accent.copy(alpha = 0.18f) else LatentColors.Control,
                                modifier = Modifier
                                    .border(
                                        1.dp,
                                        if (picked) LatentColors.Accent else LatentColors.Border,
                                        CircleShape,
                                    )
                                    .clickable {
                                        val next = selectedGroupIds.toMutableSet()
                                        if (picked && next.size > 1) next.remove(grp.id) else next.add(grp.id)
                                        selectedGroupIds = next
                                    },
                            ) {
                                Text(
                                    text = if (picked) "✓ ${grp.name}" else grp.name,
                                    fontFamily = InstrumentSans,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp,
                                    color = if (picked) LatentColors.Accent else LatentColors.Text2,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                } else if (SessionVisibility.GROUP in selectedVisibilities && persisted.groups.isEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Tip: Join or create a study group in Compete to post to group feeds.",
                        fontSize = 11.sp,
                        color = LatentColors.Text3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else if (caption.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = caption,
                    fontSize = 14.sp,
                    color = LatentColors.Text2,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(Modifier.height(14.dp))

            // Export & Share Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (isExporting) return@OutlinedButton
                        persistEdits()
                        isExporting = true
                        scope.launch {
                            val res = VideoExporter.exportSessionVideo(
                                context = context,
                                session = session,
                                stickerStyle = stickerStyle,
                                timerOverlayStyle = timerStyle,
                                trimStartFrac = trimStart,
                                trimEndFrac = trimEnd,
                                playbackSpeed = speed,
                                saveToGallery = true,
                            )
                            isExporting = false
                            res.onSuccess {
                                Toast.makeText(context, "Saved MP4 to Movies/Latent", Toast.LENGTH_LONG).show()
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
                        persistEdits()
                        isExporting = true
                        scope.launch {
                            val res = VideoExporter.exportSessionVideo(
                                context = context,
                                session = session,
                                stickerStyle = stickerStyle,
                                timerOverlayStyle = timerStyle,
                                trimStartFrac = trimStart,
                                trimEndFrac = trimEnd,
                                playbackSpeed = speed,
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

            Spacer(Modifier.height(10.dp))

            TextButton(onClick = { showDeleteConfirm = true }) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = Color(0xFFFF6B6B),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Delete video",
                    color = Color(0xFFFF6B6B),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = LatentColors.Surface,
            titleContentColor = LatentColors.Paper,
            textContentColor = LatentColors.Text2,
            title = { Text("Delete this video?", fontFamily = GambarinoSerif, fontSize = 22.sp) },
            text = {
                Text(
                    "This will permanently remove this ${session.tag} session (${Formatters.formatHoursMinutes((session.durationSeconds / 60).coerceAtLeast(1))}) and its timelapse frames. This can't be undone.",
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    viewModel.repository.deleteSession(session)
                    onClose()
                }) {
                    Text("Delete", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = LatentColors.Paper)
                }
            },
        )
    }
}
