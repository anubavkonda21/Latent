package com.example.latent.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.latent.camera.TimelapseRenderer
import com.example.latent.model.FocusSession
import com.example.latent.model.NudgeNotification
import com.example.latent.model.StickerStyle
import com.example.latent.model.TimerOverlayStyle
import com.example.latent.ui.theme.CommitMono
import com.example.latent.ui.theme.GambarinoSerif
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentText
import com.example.latent.util.Formatters
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun LatentWordmark(
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 26f,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = "Latent",
            fontFamily = GambarinoSerif,
            fontSize = fontSizeSp.sp,
            color = LatentColors.Paper,
            letterSpacing = (-0.5).sp,
        )
        Text(
            text = ".",
            fontFamily = GambarinoSerif,
            fontSize = fontSizeSp.sp,
            color = LatentColors.Accent,
        )
    }
}

@Composable
fun UserAvatarBadge(
    handle: String,
    colorHex: Long,
    size: Dp = 36.dp,
    isLive: Boolean = false,
) {
    Box(modifier = Modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(Color(colorHex).copy(alpha = 0.24f))
                .border(1.dp, Color(colorHex).copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = handle.firstOrNull()?.uppercaseChar()?.toString() ?: "L",
                fontFamily = GambarinoSerif,
                fontSize = (size.value * 0.48f).sp,
                color = LatentColors.Paper,
            )
        }
        if (isLive) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size.value * 0.34f).dp)
                    .clip(CircleShape)
                    .background(LatentColors.Recording)
                    .border(2.dp, LatentColors.Surface, CircleShape),
            )
        }
    }
}

@Composable
fun NudgeToastBanner(
    nudge: NudgeNotification?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = nudge != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier,
    ) {
        if (nudge != null) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = LatentColors.Control.copy(alpha = 0.96f),
                tonalElevation = 0.dp,
                shadowElevation = 16.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(20.dp))
                    .clickable { onDismiss() },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(LatentColors.Accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = LatentColors.OnAccent,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "LATENT · ${nudge.timeLabel.uppercase(Locale.US)}",
                            style = LatentText.MonoLabel,
                            color = LatentColors.Text2,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = nudge.message,
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = LatentColors.Paper,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss",
                            tint = LatentColors.Text3,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TimelapsePlaybackSurface(
    session: FocusSession,
    stickerStyle: StickerStyle = session.stickerStyle,
    timerOverlayStyle: TimerOverlayStyle = session.timerOverlayStyle,
    trimStartFrac: Float = session.trimStartFrac,
    trimEndFrac: Float = session.trimEndFrac,
    playbackSpeed: Float = session.playbackSpeed,
    isPlaying: Boolean = true,
    onProgressChanged: ((Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var bitmaps by remember(session.id) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var currentIndex by remember(session.id) { mutableIntStateOf(0) }

    LaunchedEffect(session.id, session.framePaths.size, session.sharedFrames.size) {
        bitmaps = TimelapseRenderer.loadSessionBitmaps(session, targetCount = 24, width = 432, height = 768)
    }

    val startIdx = remember(bitmaps, trimStartFrac) {
        if (bitmaps.isEmpty()) 0 else (trimStartFrac * bitmaps.lastIndex).toInt().coerceIn(0, bitmaps.lastIndex)
    }
    val endIdx = remember(bitmaps, trimEndFrac, startIdx) {
        if (bitmaps.isEmpty()) 0 else (trimEndFrac * bitmaps.lastIndex).toInt().coerceIn(startIdx, bitmaps.lastIndex)
    }

    LaunchedEffect(bitmaps, startIdx, endIdx, playbackSpeed, isPlaying) {
        if (bitmaps.isEmpty()) return@LaunchedEffect
        currentIndex = startIdx
        val frameDelayMs = (140L / playbackSpeed.coerceIn(0.5f, 3.0f)).toLong().coerceIn(40L, 400L)
        while (true) {
            val span = (endIdx - startIdx).coerceAtLeast(1)
            val normFrac = (currentIndex - startIdx).toFloat() / span.toFloat()
            onProgressChanged?.invoke(normFrac)
            if (!isPlaying) {
                delay(200L)
                continue
            }
            delay(frameDelayMs)
            currentIndex = if (currentIndex >= endIdx) startIdx else currentIndex + 1
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .background(LatentColors.Surface)
            .clip(RoundedCornerShape(20.dp)),
    ) {
        val scaleFactor = (maxWidth.value / 300f).coerceIn(0.45f, 1.3f)

        val currentBmp = bitmaps.getOrNull(currentIndex.coerceIn(0, (bitmaps.size - 1).coerceAtLeast(0)))
        if (currentBmp != null && !currentBmp.isRecycled) {
            Image(
                bitmap = currentBmp.asImageBitmap(),
                contentDescription = "${session.tag} timelapse",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Subtle top/bottom vignette matching website .t__shade
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.36f),
                        0.28f to Color.Transparent,
                        0.62f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.60f),
                    )
                )
        )

        val span = (endIdx - startIdx).coerceAtLeast(1)
        val frac = ((currentIndex - startIdx).toFloat() / span).coerceIn(0f, 1f)
        val hasBothOverlays = timerOverlayStyle != TimerOverlayStyle.NONE && stickerStyle != StickerStyle.NONE

        if (timerOverlayStyle != TimerOverlayStyle.NONE) {
            TimelapseTimerOverlay(
                style = timerOverlayStyle,
                session = session,
                progress = frac,
                scale = scaleFactor,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = maxHeight * if (hasBothOverlays) 0.10f else 0.16f),
            )
        }

        if (stickerStyle != StickerStyle.NONE) {
            LatentStickerOverlay(
                style = stickerStyle,
                tag = session.tag,
                durationLabel = Formatters.formatHoursMinutes((session.durationSeconds / 60).coerceAtLeast(1)),
                dateLabel = session.dateLabel,
                scale = scaleFactor,
                modifier = if (hasBothOverlays) {
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = maxHeight * 0.12f)
                } else {
                    Modifier.align(Alignment.Center)
                },
            )
        }
    }
}

@Composable
fun TimelapseTimerOverlay(
    style: TimerOverlayStyle,
    session: FocusSession,
    progress: Float,
    scale: Float,
    modifier: Modifier = Modifier,
) {
    val elapsed = (session.durationSeconds * progress).toInt()
    val remaining = (session.durationSeconds - elapsed).coerceAtLeast(0)
    val shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 10f)

    when (style) {
        TimerOverlayStyle.STOPWATCH -> {
            Text(
                text = Formatters.formatClockCompact(elapsed),
                style = TextStyle(
                    fontFamily = InstrumentSans,
                    fontWeight = FontWeight.Light,
                    fontSize = (42f * scale).sp,
                    color = LatentColors.Paper,
                    fontFeatureSettings = "tnum",
                    shadow = shadow,
                ),
                modifier = modifier,
            )
        }
        TimerOverlayStyle.TIMER -> {
            Text(
                text = Formatters.formatClockCompact(remaining),
                style = TextStyle(
                    fontFamily = InstrumentSans,
                    fontWeight = FontWeight.Light,
                    fontSize = (42f * scale).sp,
                    color = LatentColors.Paper,
                    fontFeatureSettings = "tnum",
                    shadow = shadow,
                ),
                modifier = modifier,
            )
        }
        TimerOverlayStyle.CLOCK -> {
            val (t, ampm) = Formatters.formatWallClock(session.startedAtMillis + elapsed * 1000L)
            Row(
                modifier = modifier,
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy((4f * scale).dp),
            ) {
                Text(
                    text = t,
                    style = TextStyle(
                        fontFamily = InstrumentSans,
                        fontWeight = FontWeight.Light,
                        fontSize = (38f * scale).sp,
                        color = LatentColors.Paper,
                        fontFeatureSettings = "tnum",
                        shadow = shadow,
                    ),
                )
                Text(
                    text = ampm,
                    style = TextStyle(
                        fontFamily = CommitMono,
                        fontSize = (14f * scale).sp,
                        color = LatentColors.Paper.copy(alpha = 0.88f),
                        shadow = shadow,
                    ),
                    modifier = Modifier.padding(bottom = (6f * scale).dp),
                )
            }
        }
        TimerOverlayStyle.RING -> {
            val ringSize = (98f * scale).dp
            Box(
                modifier = modifier.size(ringSize),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 3.5.dp.toPx()
                    drawCircle(
                        color = LatentColors.Paper.copy(alpha = 0.2f),
                        style = Stroke(width = strokeW),
                    )
                    drawArc(
                        color = LatentColors.Paper,
                        startAngle = -90f,
                        sweepAngle = 360f * (1f - progress),
                        useCenter = false,
                        topLeft = Offset(strokeW / 2f, strokeW / 2f),
                        size = Size(size.width - strokeW, size.height - strokeW),
                        style = Stroke(width = strokeW, cap = StrokeCap.Round),
                    )
                }
                Text(
                    text = Formatters.formatClockCompact(remaining),
                    style = TextStyle(
                        fontFamily = InstrumentSans,
                        fontWeight = FontWeight.Normal,
                        fontSize = (20f * scale).sp,
                        color = LatentColors.Paper,
                        fontFeatureSettings = "tnum",
                        shadow = shadow,
                    ),
                )
            }
        }
        TimerOverlayStyle.NONE -> Unit
    }
}

@Composable
fun LatentStickerOverlay(
    style: StickerStyle,
    tag: String,
    durationLabel: String,
    dateLabel: String,
    scale: Float,
    modifier: Modifier = Modifier,
) {
    if (style == StickerStyle.NONE) return
    val shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 2f), 10f)
    val showTag = style in listOf(StickerStyle.CLASSIC, StickerStyle.TAG_DURATION, StickerStyle.TAG)
    val showDur = style in listOf(StickerStyle.CLASSIC, StickerStyle.TAG_DURATION, StickerStyle.DURATION_DATE, StickerStyle.DURATION)
    val showDate = style in listOf(StickerStyle.CLASSIC, StickerStyle.DURATION_DATE)

    Column(
        modifier = modifier.padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy((4f * scale).dp),
    ) {
        if (showTag) {
            Text(
                text = tag.uppercase(Locale.US),
                style = TextStyle(
                    fontFamily = InstrumentSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = (13f * scale).sp,
                    letterSpacing = (2.0f * scale).sp,
                    color = LatentColors.Paper,
                    shadow = shadow,
                ),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showDur) {
            Text(
                text = durationLabel,
                style = TextStyle(
                    fontFamily = GambarinoSerif,
                    fontSize = (36f * scale).sp,
                    color = LatentColors.Paper,
                    fontFeatureSettings = "tnum",
                    shadow = shadow,
                ),
                textAlign = TextAlign.Center,
            )
        }
        if (showDate) {
            Text(
                text = dateLabel,
                style = TextStyle(
                    fontFamily = CommitMono,
                    fontSize = (10.5f * scale).sp,
                    letterSpacing = (0.5f * scale).sp,
                    color = LatentColors.Paper.copy(alpha = 0.88f),
                    shadow = shadow,
                ),
                textAlign = TextAlign.Center,
            )
        }
        Text(
            text = "Latent.",
            style = TextStyle(
                fontFamily = GambarinoSerif,
                fontSize = (16f * scale).sp,
                color = LatentColors.Accent,
                shadow = shadow,
            ),
        )
    }
}
