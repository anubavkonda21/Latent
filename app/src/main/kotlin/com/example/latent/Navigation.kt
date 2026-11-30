package com.example.latent

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.People
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.latent.model.TimerMode
import com.example.latent.ui.LatentViewModel
import com.example.latent.ui.RecordingPhase
import com.example.latent.ui.screens.CompeteScreen
import com.example.latent.ui.screens.ConnectScreen
import com.example.latent.ui.screens.EditShareStudioScreen
import com.example.latent.ui.screens.FeedScreen
import com.example.latent.ui.screens.LoginScreen
import com.example.latent.ui.screens.OnboardingScreen
import com.example.latent.ui.screens.RecordScreen
import com.example.latent.ui.screens.SettingsAndBlockerScreen
import com.example.latent.ui.screens.TrackScreen
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors

private enum class LatentTab(val label: String, val icon: ImageVector) {
    RECORD("Record", Icons.Rounded.FiberManualRecord),
    COMPETE("Compete", Icons.Rounded.EmojiEvents),
    FEED("Feed", Icons.Rounded.Home),
    TRACK("Track", Icons.Rounded.BarChart),
    CONNECT("Connect", Icons.Rounded.People),
}

@Composable
fun MainNavigation(
    requestedTab: Int = 0,
    incomingReferralInput: String? = null,
    onConsumeReferralInput: () -> Unit = {},
    viewModel: LatentViewModel = viewModel(),
) {
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val persistedState by viewModel.persistedState.collectAsStateWithLifecycle()
    val isCheckingOnboarding by viewModel.isCheckingOnboarding.collectAsStateWithLifecycle()
    val isSigningIn by viewModel.isSigningIn.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()

    // Block screenshots, screen recording, and recents previews during Login & Onboarding
    val authContext = LocalContext.current
    val protectAuthWindow = currentUser == null || !persistedState.onboardingCompleted
    DisposableEffect(authContext, protectAuthWindow) {
        val win = authContext.findActivity()?.window
        if (win != null) {
            if (protectAuthWindow) {
                win.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                win.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        onDispose {
            authContext.findActivity()?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    if (currentUser == null) {
        LoginScreen(
            isSigningIn = isSigningIn,
            errorMessage = authError,
            onClearError = { viewModel.clearAuthError() },
            onGoogleSignInClick = { activityCtx -> viewModel.signInWithGoogle(activityCtx) },
            onHandleSignIn = { handle, password -> viewModel.signInWithHandle(handle, password) },
            onHandleSignUp = { handle, password, confirm ->
                viewModel.createAccountWithHandle(handle, password, confirm)
            },
        )
        return
    }

    if (!persistedState.onboardingCompleted) {
        if (isCheckingOnboarding) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LatentColors.Bg),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = LatentColors.Accent)
            }
        } else {
            OnboardingScreen(viewModel = viewModel)
        }
        return
    }

    var selectedTab by remember(currentUser?.uid) {
        mutableIntStateOf(requestedTab.coerceIn(0, LatentTab.entries.lastIndex))
    }
    LaunchedEffect(requestedTab) {
        selectedTab = requestedTab.coerceIn(0, LatentTab.entries.lastIndex)
    }
    var showSettings by remember(currentUser?.uid) { mutableStateOf(false) }
    val appContext = LocalContext.current

    LaunchedEffect(incomingReferralInput, persistedState.onboardingCompleted, currentUser?.uid) {
        val codeOrHandle = incomingReferralInput?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (currentUser != null && persistedState.onboardingCompleted) {
            onConsumeReferralInput()
            selectedTab = LatentTab.CONNECT.ordinal
            viewModel.addFriendByInput(codeOrHandle) { res ->
                res.onFailure { err ->
                    android.widget.Toast.makeText(
                        appContext,
                        err.message ?: "Could not add friend",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    val recorder by viewModel.recorder.collectAsStateWithLifecycle()
    val studioSession by viewModel.studioSession.collectAsStateWithLifecycle()
    val incomingFriendRequests by viewModel.incomingFriendRequests.collectAsStateWithLifecycle()

    // Keep screen awake during camera timelapse / timed recording so Android doesn't sleep and interrupt CameraX or timers
    val view = LocalView.current
    val context = LocalContext.current
    val keepScreenAwake = recorder.phase == RecordingPhase.RECORDING &&
        (recorder.isCameraOn || recorder.timerMode != TimerMode.STOPWATCH)
    DisposableEffect(view, keepScreenAwake) {
        view.keepScreenOn = keepScreenAwake
        onDispose {
            view.keepScreenOn = false
        }
    }

    // Real hardware display dimming while recording on the Record tab (keeps preview visible, lowers backlight)
    val isHardwareDimmed =
        selectedTab == 0 &&
            !showSettings &&
            studioSession == null &&
            recorder.isDimmed &&
            recorder.phase == RecordingPhase.RECORDING

    LaunchedEffect(selectedTab, showSettings, studioSession != null) {
        if ((selectedTab != 0 || showSettings || studioSession != null) && recorder.isDimmed) {
            viewModel.wakeFromDim()
        }
    }

    val hostWindow = remember(context) { context.findActivity()?.window }
    DisposableEffect(hostWindow, isHardwareDimmed) {
        if (hostWindow != null) {
            val targetBrightness = if (isHardwareDimmed) {
                0.01f
            } else {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            if (hostWindow.attributes.screenBrightness != targetBrightness) {
                hostWindow.attributes = hostWindow.attributes.apply {
                    screenBrightness = targetBrightness
                }
            }
        }
        onDispose {
            if (hostWindow != null &&
                hostWindow.attributes.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            ) {
                hostWindow.attributes = hostWindow.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }

    // Honest clock rule: pause immediately when user switches out of Latent
    DisposableEffect(viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                Lifecycle.Event.ON_START -> viewModel.onAppForegrounded()
                else -> Unit
            }
        }
        val processLifecycle = ProcessLifecycleOwner.get().lifecycle
        processLifecycle.addObserver(observer)
        onDispose { processLifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LatentColors.Bg)
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f)) {
                when (LatentTab.entries[selectedTab]) {
                    LatentTab.RECORD -> RecordScreen(
                        viewModel = viewModel,
                        onOpenSettings = { showSettings = true },
                    )
                    LatentTab.COMPETE -> CompeteScreen(viewModel = viewModel)
                    LatentTab.FEED -> FeedScreen(viewModel = viewModel)
                    LatentTab.TRACK -> TrackScreen(
                        viewModel = viewModel,
                        onOpenSettings = { showSettings = true },
                    )
                    LatentTab.CONNECT -> ConnectScreen(viewModel = viewModel)
                }
            }

            HorizontalDivider(color = LatentColors.Border, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LatentColors.Bg)
                    .navigationBarsPadding()
                    .padding(vertical = 8.dp, horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LatentTab.entries.forEachIndexed { idx, tab ->
                    val active = selectedTab == idx
                    val tint = when {
                        active && tab == LatentTab.RECORD && recorder.phase == RecordingPhase.RECORDING -> LatentColors.Recording
                        active -> LatentColors.Accent
                        else -> LatentColors.Text3
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { selectedTab = idx }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Box {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier.size(21.dp),
                            )
                            if (tab == LatentTab.CONNECT && incomingFriendRequests.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(7.dp)
                                        .background(LatentColors.Accent, CircleShape)
                                )
                            }
                        }
                        Text(
                            text = tab.label,
                            fontFamily = InstrumentSans,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 11.sp,
                            color = if (active) LatentColors.Paper else LatentColors.Text3,
                        )
                    }
                }
            }
        }

        if (showSettings) {
            SettingsAndBlockerScreen(
                viewModel = viewModel,
                onClose = { showSettings = false },
            )
        }

        studioSession?.let { session ->
            EditShareStudioScreen(
                session = session,
                viewModel = viewModel,
                onClose = { viewModel.closeStudio() },
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
