package com.example.latent.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Brightness2
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.latent.model.FocusTag
import com.example.latent.model.PomodoroPhase
import com.example.latent.model.SessionVisibility
import com.example.latent.model.TimerMode
import com.example.latent.ui.LatentViewModel
import com.example.latent.ui.RecordingPhase
import com.example.latent.ui.components.LatentWordmark
import com.example.latent.ui.theme.CommitMono
import com.example.latent.ui.theme.GambarinoSerif
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentText
import com.example.latent.util.Formatters
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecordScreen(
    viewModel: LatentViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val persisted by viewModel.persistedState.collectAsStateWithLifecycle()
    val recorder by viewModel.recorder.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val isPomodoroBreak = recorder.isPomodoroBreak
    val shouldShowCameraPreview = recorder.isCameraOn && hasCameraPermission && !isPomodoroBreak

    // Explicitly unbind all CameraX use cases whenever camera is off or Pomodoro enters Break
    LaunchedEffect(shouldShowCameraPreview) {
        if (!shouldShowCameraPreview) {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                runCatching { future.get().unbindAll() }
            }, ContextCompat.getMainExecutor(context))
        }
    }

    var showTagSheet by remember { mutableStateOf(false) }
    var showVisibilitySheet by remember { mutableStateOf(false) }

    val selectedTag = remember(persisted.tags, persisted.selectedTagName) {
        persisted.tags.find { it.name == persisted.selectedTagName } ?: persisted.tags.first()
    }

    val displaySeconds = remember(recorder) {
        when (recorder.timerMode) {
            TimerMode.STOPWATCH -> recorder.elapsedSeconds
            TimerMode.TIMER -> (recorder.goalSeconds - recorder.elapsedSeconds).coerceAtLeast(0)
            TimerMode.POMODORO -> {
                val target = if (recorder.pomodoroPhase == PomodoroPhase.FOCUS) {
                    persisted.pomodoroFocusMinutes * 60
                } else {
                    persisted.pomodoroBreakMinutes * 60
                }
                (target - recorder.phaseElapsedSeconds).coerceAtLeast(0)
            }
        }
    }

    val modeSubtitle = remember(recorder, persisted) {
        when (recorder.timerMode) {
            TimerMode.STOPWATCH -> "STOPWATCH"
            TimerMode.TIMER -> "GOAL · ${persisted.goalMinutes}M"
            TimerMode.POMODORO -> if (recorder.pomodoroPhase == PomodoroPhase.BREAK) {
                "POMODORO · ${persisted.pomodoroBreakMinutes}M BREAK"
            } else {
                "POMODORO · FOCUS ${recorder.pomodoroRound}"
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LatentColors.Bg),
    ) {
        // 1. Camera Preview OR Atmospheric Camera-Off / Break Canvas
        if (shouldShowCameraPreview) {
            CameraFocusPreview(
                useFrontCamera = recorder.useFrontCamera,
                isRecording = recorder.isCameraCaptureAllowed,
                onAnalyzeFrame = { image ->
                    val buf = viewModel.getCaptureBuffer()
                    val now = System.currentTimeMillis()
                    if (buf != null && viewModel.recorder.value.isCameraCaptureAllowed && buf.shouldCaptureNow(now)) {
                        buf.saveCameraFrame(image, now)
                        viewModel.onFrameSaved()
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            // Top & bottom contrast gradient over live camera
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.65f),
                            0.35f to Color.Black.copy(alpha = 0.12f),
                            0.72f to Color.Black.copy(alpha = 0.28f),
                            1f to LatentColors.Bg.copy(alpha = 0.92f),
                        )
                    )
            )
        } else {
            // Pure Focus Timer / Camera-Off / Pomodoro Break ambient canvas
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                if (isPomodoroBreak) Color(0xFF85977A).copy(alpha = 0.22f)
                                else Color(selectedTag.colorHex).copy(alpha = 0.16f),
                                LatentColors.Bg,
                            ),
                        )
                    ),
            )
            if (isPomodoroBreak) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = LatentColors.Surface.copy(alpha = 0.92f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 32.dp)
                        .padding(top = 36.dp)
                        .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(18.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "${persisted.pomodoroBreakMinutes}-minute break",
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            color = LatentColors.Paper,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Camera stopped recording. You'll hear a sound when break finishes for round ${recorder.pomodoroRound + 1}.",
                            fontSize = 13.sp,
                            color = LatentColors.Text2,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(10.dp))
                        TextButton(onClick = { viewModel.skipPomodoroBreak() }) {
                            Text(
                                text = "Skip break",
                                color = LatentColors.Accent,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            } else if (recorder.isCameraOn && !hasCameraPermission) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = LatentColors.Surface.copy(alpha = 0.92f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 32.dp)
                        .padding(top = 180.dp)
                        .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(18.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "Turn on Focus Camera",
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = LatentColors.Paper,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Record ~10s timelapses of your desk, or switch Camera Off for a pure focus clock.",
                            fontSize = 13.sp,
                            color = LatentColors.Text2,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LatentColors.Accent,
                                    contentColor = LatentColors.OnAccent,
                                ),
                                shape = CircleShape,
                            ) {
                                Text("Enable Camera", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                            TextButton(onClick = { viewModel.toggleCameraOn() }) {
                                Text("Camera Off", color = LatentColors.Text2, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }

        // 2. Main Foreground Controls
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (recorder.phase) {
                    RecordingPhase.IDLE -> LatentWordmark(fontSizeSp = 24f)
                    RecordingPhase.RECORDING -> RecordingStatusPill(
                        isPaused = false,
                        isBreak = isPomodoroBreak,
                        frames = recorder.capturedFramesCount,
                        isCameraOn = recorder.isCameraOn,
                    )
                    RecordingPhase.PAUSED -> RecordingStatusPill(
                        isPaused = true,
                        isBreak = false,
                        frames = recorder.capturedFramesCount,
                        isCameraOn = recorder.isCameraOn,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Settings button
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(LatentColors.Surface.copy(alpha = 0.85f))
                            .border(1.dp, LatentColors.BorderStrong, CircleShape)
                            .clickable { onOpenSettings() },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = LatentColors.Paper,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    // Camera On / Off toggle
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(LatentColors.Surface.copy(alpha = 0.85f))
                            .border(1.dp, LatentColors.BorderStrong, CircleShape)
                            .clickable { viewModel.toggleCameraOn() },
                    ) {
                        Icon(
                            imageVector = if (recorder.isCameraOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                            contentDescription = "Toggle camera",
                            tint = if (recorder.isCameraOn) LatentColors.Paper else LatentColors.Text3,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    if (recorder.isCameraOn && recorder.phase != RecordingPhase.PAUSED && !isPomodoroBreak) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(LatentColors.Surface.copy(alpha = 0.85f))
                                .border(1.dp, LatentColors.BorderStrong, CircleShape)
                                .clickable { viewModel.flipCamera() },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cameraswitch,
                                contentDescription = "Flip camera",
                                tint = LatentColors.Paper,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    if (recorder.phase == RecordingPhase.RECORDING) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(LatentColors.Surface.copy(alpha = 0.85f))
                                .border(1.dp, LatentColors.BorderStrong, CircleShape)
                                .clickable { viewModel.dimNow() },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Brightness2,
                                contentDescription = "Dim screen",
                                tint = LatentColors.Accent,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            // Clock + Mode label
            Text(
                text = Formatters.formatHms(displaySeconds),
                style = LatentText.ClockSerif,
                color = LatentColors.Paper,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = modeSubtitle,
                style = LatentText.MonoLabel,
                color = LatentColors.Paper.copy(alpha = 0.72f),
            )

            // Tag + Visibility chips
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = LatentColors.Surface.copy(alpha = 0.78f),
                    modifier = Modifier
                        .border(1.dp, LatentColors.BorderStrong, CircleShape)
                        .clickable(enabled = recorder.phase == RecordingPhase.IDLE) { showTagSheet = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(selectedTag.colorHex))
                        )
                        Text(
                            text = selectedTag.name,
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = LatentColors.Paper,
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = LatentColors.Surface.copy(alpha = 0.78f),
                    modifier = Modifier
                        .border(1.dp, LatentColors.BorderStrong, CircleShape)
                        .clickable { showVisibilitySheet = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = when (persisted.selectedVisibility) {
                                SessionVisibility.PRIVATE -> Icons.Rounded.Lock
                                SessionVisibility.FRIENDS -> Icons.Rounded.People
                                SessionVisibility.GROUP -> Icons.Rounded.Public
                            },
                            contentDescription = null,
                            tint = LatentColors.Accent,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = persisted.selectedVisibility.label,
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = LatentColors.Paper,
                        )
                    }
                }
            }

            // Goal quick presets when idle in Timer mode
            if (recorder.phase == RecordingPhase.IDLE && recorder.timerMode == TimerMode.TIMER) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(25, 50, 90, 120).forEach { mins ->
                        val active = persisted.goalMinutes == mins
                        Surface(
                            shape = CircleShape,
                            color = if (active) LatentColors.Paper else LatentColors.Control.copy(alpha = 0.85f),
                            modifier = Modifier.clickable { viewModel.setGoalMinutes(mins) },
                        ) {
                            Text(
                                text = "${mins}m",
                                fontFamily = CommitMono,
                                fontSize = 11.sp,
                                color = if (active) LatentColors.Bg else LatentColors.Text2,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            // Pause honest-clock chip (when paused or auto-paused on leaving app)
            AnimatedVisibility(
                visible = recorder.phase == RecordingPhase.PAUSED,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 18.dp),
                ) {
                    if (recorder.pauseReasonChip != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = LatentColors.Surface.copy(alpha = 0.94f),
                            modifier = Modifier.border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(16.dp)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(LatentColors.Recording.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Pause,
                                        contentDescription = null,
                                        tint = LatentColors.Recording,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                Column {
                                    Text(
                                        text = "You left Latent",
                                        fontFamily = InstrumentSans,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = LatentColors.Paper,
                                    )
                                    Text(
                                        text = recorder.pauseReasonChip ?: "",
                                        fontSize = 12.sp,
                                        color = LatentColors.Text2,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(
                        text = "SESSION WAITS ${Formatters.formatMs(recorder.pauseGraceRemainingSeconds)}",
                        style = LatentText.MonoLabel,
                        color = LatentColors.Accent,
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // Subtle honest-clock / camera-off hint when idle
            if (recorder.phase == RecordingPhase.IDLE) {
                Text(
                    text = if (recorder.isCameraOn) {
                        "Switch apps and the clock stops · screen auto-dims to save battery"
                    } else {
                        "Camera is off · turn on the camera button above to start a session"
                    },
                    fontSize = 12.sp,
                    color = LatentColors.Text2.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            // Mode switcher (when idle)
            AnimatedVisibility(visible = recorder.phase == RecordingPhase.IDLE) {
                Row(
                    modifier = Modifier
                        .padding(bottom = 16.dp)
                        .clip(CircleShape)
                        .background(LatentColors.Surface.copy(alpha = 0.85f))
                        .border(1.dp, LatentColors.Border, CircleShape)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TimerMode.entries.forEach { mode ->
                        val selected = recorder.timerMode == mode
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) LatentColors.Paper else Color.Transparent)
                                .clickable { viewModel.setTimerMode(mode) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = mode.label,
                                fontFamily = InstrumentSans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = if (selected) LatentColors.Bg else LatentColors.Text2,
                            )
                        }
                    }
                }
            }

            // Bottom Record Dial OR Paused Action Buttons
            if (recorder.phase == RecordingPhase.PAUSED) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = { viewModel.resumeRecording() },
                            enabled = recorder.isCameraOn,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LatentColors.Paper,
                                contentColor = LatentColors.Bg,
                                disabledContainerColor = LatentColors.Control,
                                disabledContentColor = LatentColors.Text3,
                            ),
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                        ) {
                            Text(
                                text = if (recorder.isCameraOn) "Resume" else "Camera off",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                            )
                        }
                        Button(
                            onClick = { viewModel.finishRecording() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LatentColors.Control,
                                contentColor = LatentColors.Paper,
                            ),
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                        ) {
                            Text("Finish", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                    }
                    TextButton(onClick = { viewModel.discardRecording() }) {
                        Text("Discard session", fontSize = 12.sp, color = LatentColors.Text3)
                    }
                }
            } else {
                val canStart = recorder.phase != RecordingPhase.IDLE || recorder.isCameraOn
                RecordDialControl(
                    isRecording = recorder.phase == RecordingPhase.RECORDING,
                    enabled = canStart,
                    elapsedSeconds = recorder.elapsedSeconds,
                    onClick = {
                        if (recorder.phase == RecordingPhase.IDLE) {
                            if (recorder.isCameraOn) {
                                if (recorder.timerMode != TimerMode.STOPWATCH &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                viewModel.startRecording()
                            }
                        } else {
                            viewModel.pauseRecording()
                        }
                    },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = when {
                        recorder.phase != RecordingPhase.IDLE -> "TAP TO PAUSE"
                        recorder.isCameraOn -> "TAP TO RECORD"
                        else -> "TURN ON CAMERA TO RECORD"
                    },
                    style = LatentText.MonoLabel,
                    color = if (canStart) LatentColors.Text3 else LatentColors.Recording.copy(alpha = 0.85f),
                )
            }
        }

        // 3. Hardware Screen Dimming Tap-to-Wake Layer (camera preview remains visible under real hardware brightness dim)
        AnimatedVisibility(
            visible = recorder.isDimmed && recorder.phase == RecordingPhase.RECORDING,
            enter = fadeIn(tween(450)),
            exit = fadeOut(tween(220)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { viewModel.wakeFromDim() },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Surface(
                    shape = CircleShape,
                    color = LatentColors.Surface.copy(alpha = 0.55f),
                    modifier = Modifier
                        .padding(bottom = 34.dp)
                        .border(1.dp, LatentColors.BorderStrong.copy(alpha = 0.5f), CircleShape),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Brightness2,
                            contentDescription = null,
                            tint = LatentColors.Paper.copy(alpha = 0.72f),
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "Screen dimmed · Tap anywhere to wake",
                            fontFamily = InstrumentSans,
                            fontSize = 12.sp,
                            color = LatentColors.Paper.copy(alpha = 0.72f),
                        )
                    }
                }
            }
        }
    }

    if (showTagSheet) {
        TagPickerSheet(
            tags = persisted.tags,
            selectedTagName = persisted.selectedTagName,
            onSelectTag = {
                viewModel.selectTag(it)
                showTagSheet = false
            },
            onCreateTag = { name, color ->
                viewModel.repository.addCustomTag(name, color)
                showTagSheet = false
            },
            onDismiss = { showTagSheet = false },
        )
    }

    if (showVisibilitySheet) {
        VisibilityPickerSheet(
            selected = persisted.selectedVisibility,
            onSelect = {
                viewModel.repository.selectVisibility(it)
                showVisibilitySheet = false
            },
            onDismiss = { showVisibilitySheet = false },
        )
    }
}

@Composable
private fun RecordingStatusPill(
    isPaused: Boolean,
    isBreak: Boolean,
    frames: Int,
    isCameraOn: Boolean,
) {
    val inf = rememberInfiniteTransition(label = "rec_dot")
    val alpha by inf.animateFloat(
        initialValue = 1f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "blink",
    )

    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.52f),
        modifier = Modifier.border(1.dp, LatentColors.BorderStrong, CircleShape),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isPaused -> LatentColors.Text2
                            isBreak -> Color(0xFF85977A).copy(alpha = alpha)
                            isCameraOn -> LatentColors.Recording.copy(alpha = alpha)
                            else -> LatentColors.Accent.copy(alpha = alpha)
                        }
                    )
            )
            Text(
                text = when {
                    isPaused -> "PAUSED"
                    isBreak -> "BREAK · CAM OFF"
                    isCameraOn -> "REC · ${frames}F"
                    else -> "TIMER"
                },
                style = LatentText.MonoLabel,
                color = LatentColors.Paper,
            )
        }
    }
}

@Composable
private fun RecordDialControl(
    isRecording: Boolean,
    enabled: Boolean,
    elapsedSeconds: Int,
    onClick: () -> Unit,
) {
    val cornerRadius by animateDpAsState(
        targetValue = if (isRecording) 14.dp else 30.dp,
        animationSpec = tween(260),
        label = "dial_corner",
    )
    val innerSize by animateDpAsState(
        targetValue = if (isRecording) 40.dp else 58.dp,
        animationSpec = tween(260),
        label = "dial_size",
    )

    val litTicks = if (isRecording) ((elapsedSeconds % 60) + 1) else 0

    Box(
        modifier = Modifier
            .size(104.dp)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val totalTicks = 48
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = size.minDimension / 2f - 2.dp.toPx()
            val innerR = outerR - 8.dp.toPx()

            for (i in 0 until totalTicks) {
                val angleRad = ((i.toFloat() / totalTicks) * 360f - 90f) * (PI / 180.0)
                val lit = isRecording && (i.toFloat() / totalTicks) <= (litTicks / 60f)
                val x1 = cx + (innerR * cos(angleRad)).toFloat()
                val y1 = cy + (innerR * sin(angleRad)).toFloat()
                val x2 = cx + (outerR * cos(angleRad)).toFloat()
                val y2 = cy + (outerR * sin(angleRad)).toFloat()
                drawLine(
                    color = when {
                        lit -> LatentColors.Accent
                        enabled -> LatentColors.Paper.copy(alpha = 0.28f)
                        else -> LatentColors.Paper.copy(alpha = 0.12f)
                    },
                    start = Offset(x1, y1),
                    end = Offset(x2, y2),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }

        Box(
            modifier = Modifier
                .size(innerSize)
                .clip(RoundedCornerShape(cornerRadius))
                .background(if (enabled) LatentColors.Accent else LatentColors.Accent.copy(alpha = 0.28f)),
        )
    }
}

@Composable
private fun CameraFocusPreview(
    useFrontCamera: Boolean,
    isRecording: Boolean,
    onAnalyzeFrame: (androidx.camera.core.ImageProxy) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val latestIsRecording = remember { mutableStateOf(isRecording) }
    latestIsRecording.value = isRecording
    val boundProvider = remember { mutableStateOf<ProcessCameraProvider?>(null) }
    val boundPreview = remember { mutableStateOf<Preview?>(null) }
    val boundAnalysis = remember { mutableStateOf<ImageAnalysis?>(null) }
    val isDisposed = remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            isDisposed.value = true
            runCatching { boundAnalysis.value?.clearAnalyzer() }
            runCatching { boundPreview.value?.surfaceProvider = null }
            runCatching { boundProvider.value?.unbindAll() }
            boundAnalysis.value = null
            boundPreview.value = null
            boundProvider.value = null
            executor.shutdownNow()
        }
    }

    LaunchedEffect(useFrontCamera) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            if (isDisposed.value || executor.isShutdown) return@addListener
            try {
                val cameraProvider = providerFuture.get()
                if (isDisposed.value) {
                    cameraProvider.unbindAll()
                    return@addListener
                }
                boundProvider.value = cameraProvider
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { imgAnalysis ->
                        imgAnalysis.setAnalyzer(executor) { image ->
                            if (!isDisposed.value && latestIsRecording.value) {
                                onAnalyzeFrame(image)
                            }
                            image.close()
                        }
                    }

                boundPreview.value = preview
                boundAnalysis.value = analysis

                val selector = if (useFrontCamera && cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            } catch (_: Exception) {
            }
        }, ContextCompat.getMainExecutor(context))
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TagPickerSheet(
    tags: List<FocusTag>,
    selectedTagName: String,
    onSelectTag: (FocusTag) -> Unit,
    onCreateTag: (String, Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var newTagName by remember { mutableStateOf("") }
    val palette = listOf(0xFFC2A24E, 0xFFC0705A, 0xFF85977A, 0xFFA86597, 0xFF658BA8, 0xFF8E7BA6)
    var pickedColor by remember { mutableStateOf(palette.first()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LatentColors.Surface,
        contentColor = LatentColors.Paper,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text("Tag this session", fontFamily = GambarinoSerif, fontSize = 26.sp, color = LatentColors.Paper)
            Spacer(Modifier.height(14.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tags.forEach { tag ->
                    val active = tag.name == selectedTagName
                    Surface(
                        shape = CircleShape,
                        color = if (active) LatentColors.Paper else LatentColors.Control,
                        modifier = Modifier.clickable { onSelectTag(tag) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(tag.colorHex))
                            )
                            Text(
                                text = tag.name,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = if (active) LatentColors.Bg else LatentColors.Paper,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text("OR CREATE NEW TAG", style = LatentText.MonoLabel, color = LatentColors.Text3)
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = newTagName,
                    onValueChange = { newTagName = it },
                    placeholder = { Text("e.g. Organic Chem", color = LatentColors.Text3) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LatentColors.Accent,
                        unfocusedBorderColor = LatentColors.BorderStrong,
                        focusedTextColor = LatentColors.Paper,
                        unfocusedTextColor = LatentColors.Paper,
                    ),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { if (newTagName.isNotBlank()) onCreateTag(newTagName, pickedColor) },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(LatentColors.Accent),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add tag", tint = LatentColors.OnAccent)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                palette.forEach { hex ->
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                width = if (pickedColor == hex) 2.5.dp else 0.dp,
                                color = if (pickedColor == hex) LatentColors.Paper else Color.Transparent,
                                shape = CircleShape,
                            )
                            .clickable { pickedColor = hex }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VisibilityPickerSheet(
    selected: SessionVisibility,
    onSelect: (SessionVisibility) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = LatentColors.Surface,
        contentColor = LatentColors.Paper,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Who can see this session?", fontFamily = GambarinoSerif, fontSize = 26.sp, color = LatentColors.Paper)
            SessionVisibility.entries.forEach { vis ->
                val active = vis == selected
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (active) LatentColors.Control else LatentColors.Bg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (active) LatentColors.Accent else LatentColors.Border,
                            RoundedCornerShape(16.dp),
                        )
                        .clickable { onSelect(vis) },
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = vis.label,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = if (active) LatentColors.Accent else LatentColors.Paper,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = vis.subtitle,
                            fontSize = 13.sp,
                            color = LatentColors.Text2,
                        )
                    }
                }
            }
        }
    }
}
