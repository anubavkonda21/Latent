package com.example.latent.ui

import android.app.Application
import android.content.Context
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.latent.LatentApplication
import com.example.latent.blocker.AppBlockerManager
import com.example.latent.camera.TimelapseCaptureBuffer
import com.example.latent.model.FocusSession
import com.example.latent.model.FocusTag
import com.example.latent.model.PomodoroPhase
import com.example.latent.model.StatsTimeframe
import com.example.latent.model.StickerStyle
import com.example.latent.model.TimerMode
import com.example.latent.model.TimerOverlayStyle
import com.example.latent.model.SessionVisibility
import com.example.latent.util.Formatters
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RecordingPhase {
    IDLE,
    RECORDING,
    PAUSED,
}

data class RecorderUiState(
    val phase: RecordingPhase = RecordingPhase.IDLE,
    val timerMode: TimerMode = TimerMode.STOPWATCH,
    val pomodoroPhase: PomodoroPhase = PomodoroPhase.FOCUS,
    val pomodoroRound: Int = 1,
    val isCameraOn: Boolean = true,
    val useFrontCamera: Boolean = true,
    val isDimmed: Boolean = false,
    val elapsedSeconds: Int = 0,
    val phaseElapsedSeconds: Int = 0,
    val goalSeconds: Int = 50 * 60,
    val pauseGraceRemainingSeconds: Int = 15 * 60,
    val pauseReasonChip: String? = null,
    val blockedAppWarning: String? = null,
    val capturedFramesCount: Int = 0,
    val activeSessionStartedAt: Long = 0L,
    val activeSessionId: String = "",
)

class LatentViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LatentApplication
    val authManager = app.authManager
    val repository = app.repository

    val currentUser = authManager.currentUser
    val persistedState = repository.state
    val feedSessions = repository.feedSessions
    val liveFriends = repository.liveFriends
    val activeNudge = repository.activeNudge

    private val _isSigningIn = MutableStateFlow(false)
    val isSigningIn: StateFlow<Boolean> = _isSigningIn.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _recorder = MutableStateFlow(
        RecorderUiState(goalSeconds = repository.state.value.goalMinutes * 60)
    )
    val recorder: StateFlow<RecorderUiState> = _recorder.asStateFlow()

    private val _studioSession = MutableStateFlow<FocusSession?>(null)
    val studioSession: StateFlow<FocusSession?> = _studioSession.asStateFlow()

    private val _selectedTimeframe = MutableStateFlow(StatsTimeframe.WEEK)
    val selectedTimeframe: StateFlow<StatsTimeframe> = _selectedTimeframe.asStateFlow()

    private var captureBuffer: TimelapseCaptureBuffer? = null
    private var tickerJob: Job? = null
    private var idleDimSeconds = 0

    init {
        viewModelScope.launch {
            authManager.currentUser.collectLatest { user ->
                repository.bindUser(user)
                if (user == null) {
                    discardRecording()
                    _studioSession.value = null
                } else {
                    _recorder.update { it.copy(goalSeconds = repository.state.value.goalMinutes * 60) }
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(1000L)
                repository.tickLiveFriends()
            }
        }
    }

    fun signInWithGoogle(activityContext: Context) {
        if (_isSigningIn.value) return
        _authError.value = null
        _isSigningIn.value = true
        viewModelScope.launch {
            val res = authManager.signInWithGoogle(activityContext)
            _isSigningIn.value = false
            res.onFailure { err ->
                _authError.value = err.message ?: "Google sign-in failed."
            }
        }
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun signOut(context: Context) {
        discardRecording()
        _studioSession.value = null
        viewModelScope.launch {
            repository.setLiveRecordingStatus(false, null, null)
            authManager.signOut(context)
        }
    }

    fun joinStudyGroupByCode(code: String, onComplete: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val res = repository.joinStudyGroupByCode(code)
            onComplete(res)
        }
    }

    fun getCaptureBuffer(): TimelapseCaptureBuffer? = captureBuffer

    fun setTimerMode(mode: TimerMode) {
        if (_recorder.value.phase != RecordingPhase.IDLE) return
        val st = persistedState.value
        _recorder.update {
            it.copy(
                timerMode = mode,
                goalSeconds = st.goalMinutes * 60,
                pomodoroPhase = PomodoroPhase.FOCUS,
                pomodoroRound = 1,
            )
        }
    }

    fun setGoalMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(5, 240)
        repository.updateSettings(goalMinutes = clamped)
        if (_recorder.value.phase == RecordingPhase.IDLE) {
            _recorder.update { it.copy(goalSeconds = clamped * 60) }
        }
    }

    fun toggleCameraOn() {
        _recorder.update { it.copy(isCameraOn = !it.isCameraOn) }
    }

    fun flipCamera() {
        _recorder.update { it.copy(useFrontCamera = !it.useFrontCamera) }
    }

    fun wakeFromDim() {
        idleDimSeconds = 0
        _recorder.update { it.copy(isDimmed = false) }
    }

    fun dimNow() {
        if (_recorder.value.phase == RecordingPhase.RECORDING) {
            _recorder.update { it.copy(isDimmed = true) }
        }
    }

    fun startRecording() {
        val sessionId = "rec-${System.currentTimeMillis()}"
        val dir = repository.timelapseDirFor(sessionId)
        captureBuffer = TimelapseCaptureBuffer(dir)
        idleDimSeconds = 0
        val st = persistedState.value
        val startedAt = System.currentTimeMillis()
        _recorder.update {
            it.copy(
                phase = RecordingPhase.RECORDING,
                elapsedSeconds = 0,
                phaseElapsedSeconds = 0,
                pomodoroPhase = PomodoroPhase.FOCUS,
                pomodoroRound = 1,
                goalSeconds = st.goalMinutes * 60,
                pauseGraceRemainingSeconds = 15 * 60,
                pauseReasonChip = null,
                blockedAppWarning = null,
                capturedFramesCount = 0,
                isDimmed = false,
                activeSessionStartedAt = startedAt,
                activeSessionId = sessionId,
            )
        }
        repository.setLiveRecordingStatus(true, st.selectedTagName, startedAt)
        startTicker()
    }

    fun pauseRecording(reason: String? = null, blockedAppName: String? = null) {
        if (_recorder.value.phase != RecordingPhase.RECORDING) return
        _recorder.update {
            it.copy(
                phase = RecordingPhase.PAUSED,
                isDimmed = false,
                pauseGraceRemainingSeconds = 15 * 60,
                pauseReasonChip = reason,
                blockedAppWarning = blockedAppName,
            )
        }
        repository.setLiveRecordingStatus(false, null, null)
    }

    fun resumeRecording() {
        if (_recorder.value.phase != RecordingPhase.PAUSED) return
        idleDimSeconds = 0
        _recorder.update {
            it.copy(
                phase = RecordingPhase.RECORDING,
                pauseReasonChip = null,
                blockedAppWarning = null,
            )
        }
        val st = persistedState.value
        repository.setLiveRecordingStatus(
            true,
            st.selectedTagName,
            System.currentTimeMillis() - _recorder.value.elapsedSeconds * 1000L,
        )
    }

    fun finishRecording(): FocusSession? {
        tickerJob?.cancel()
        tickerJob = null
        val snap = _recorder.value
        if (snap.phase == RecordingPhase.IDLE) return null

        val frames = captureBuffer?.snapshotFramePaths() ?: emptyList()
        captureBuffer = null

        val st = persistedState.value
        val activeTag = st.tags.find { it.name == st.selectedTagName } ?: st.tags.first()
        val finalDuration = snap.elapsedSeconds.coerceAtLeast(5)

        val saved = repository.saveCompletedSession(
            tag = activeTag,
            durationSeconds = finalDuration,
            startedAtMillis = snap.activeSessionStartedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
            visibility = st.selectedVisibility,
            isCameraOn = snap.isCameraOn,
            framePaths = frames,
        )

        _recorder.value = RecorderUiState(
            timerMode = snap.timerMode,
            isCameraOn = snap.isCameraOn,
            useFrontCamera = snap.useFrontCamera,
            goalSeconds = st.goalMinutes * 60,
        )
        _studioSession.value = saved
        return saved
    }

    fun discardRecording() {
        tickerJob?.cancel()
        tickerJob = null
        captureBuffer = null
        repository.setLiveRecordingStatus(false, null, null)
        val snap = _recorder.value
        _recorder.value = RecorderUiState(
            timerMode = snap.timerMode,
            isCameraOn = snap.isCameraOn,
            useFrontCamera = snap.useFrontCamera,
            goalSeconds = persistedState.value.goalMinutes * 60,
        )
    }

    fun onFrameSaved() {
        val count = captureBuffer?.frameCount() ?: 0
        _recorder.update { it.copy(capturedFramesCount = count) }
    }

    fun onAppBackgrounded() {
        val snap = _recorder.value
        if (snap.phase != RecordingPhase.RECORDING) return
        val st = persistedState.value
        if (!st.pauseOnAppSwitch) return

        val ctx = getApplication<Application>()
        val pm = ctx.getSystemService(PowerManager::class.java)
        val screenInteractive = pm?.isInteractive ?: true

        if (!screenInteractive && !snap.isCameraOn) {
            return
        }

        val clockText = Formatters.formatHms(snap.elapsedSeconds)
        val fgPkg = if (st.appBlockerEnabled) AppBlockerManager.detectForegroundPackage(ctx) else null
        val blockedMatch = st.blockedApps.find { it.isBlocked && it.packageName == fgPkg }

        pauseRecording(
            reason = "You left Latent · session paused at $clockText",
            blockedAppName = blockedMatch?.appName,
        )
        AppBlockerManager.notifyFocusShieldTriggered(ctx, blockedMatch?.appName, clockText)
    }

    fun onAppForegrounded() {
        val snap = _recorder.value
        if (snap.phase == RecordingPhase.RECORDING) {
            _recorder.update { it.copy(blockedAppWarning = null) }
        }
    }

    fun openStudio(session: FocusSession) {
        _studioSession.value = session
    }

    fun closeStudio() {
        _studioSession.value = null
    }

    fun saveStudioEdits(
        sessionId: String,
        stickerStyle: StickerStyle,
        timerOverlayStyle: TimerOverlayStyle,
        trimStartFrac: Float,
        trimEndFrac: Float,
        playbackSpeed: Float,
        visibility: SessionVisibility,
        caption: String,
    ) {
        repository.updateSessionEdits(
            sessionId = sessionId,
            stickerStyle = stickerStyle,
            timerOverlayStyle = timerOverlayStyle,
            trimStartFrac = trimStartFrac,
            trimEndFrac = trimEndFrac,
            playbackSpeed = playbackSpeed,
            visibility = visibility,
            caption = caption,
        )
        _studioSession.value = persistedState.value.sessions.find { it.id == sessionId }
    }

    fun setTimeframe(tf: StatsTimeframe) {
        _selectedTimeframe.value = tf
    }

    fun selectTag(tag: FocusTag) = repository.selectTag(tag.name)

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val snap = _recorder.value
                val st = persistedState.value
                when (snap.phase) {
                    RecordingPhase.IDLE -> break
                    RecordingPhase.RECORDING -> {
                        idleDimSeconds++
                        val shouldAutoDim = st.autoDimEnabled && !snap.isDimmed && idleDimSeconds >= 12

                        if (snap.timerMode == TimerMode.POMODORO) {
                            val focusTarget = st.pomodoroFocusMinutes * 60
                            val breakTarget = st.pomodoroBreakMinutes * 60
                            val nextPhaseElapsed = snap.phaseElapsedSeconds + 1
                            val isFocus = snap.pomodoroPhase == PomodoroPhase.FOCUS
                            val limit = if (isFocus) focusTarget else breakTarget
                            val nextTotalElapsed = if (isFocus) snap.elapsedSeconds + 1 else snap.elapsedSeconds

                            if (nextPhaseElapsed >= limit) {
                                val nextPomodoroPhase = if (isFocus) PomodoroPhase.BREAK else PomodoroPhase.FOCUS
                                val nextRound = if (!isFocus) snap.pomodoroRound + 1 else snap.pomodoroRound
                                _recorder.update {
                                    it.copy(
                                        elapsedSeconds = nextTotalElapsed,
                                        phaseElapsedSeconds = 0,
                                        pomodoroPhase = nextPomodoroPhase,
                                        pomodoroRound = nextRound,
                                        isDimmed = if (shouldAutoDim) true else it.isDimmed,
                                    )
                                }
                            } else {
                                _recorder.update {
                                    it.copy(
                                        elapsedSeconds = nextTotalElapsed,
                                        phaseElapsedSeconds = nextPhaseElapsed,
                                        isDimmed = if (shouldAutoDim) true else it.isDimmed,
                                    )
                                }
                            }
                        } else {
                            val nextElapsed = snap.elapsedSeconds + 1
                            if (snap.timerMode == TimerMode.TIMER && nextElapsed >= snap.goalSeconds) {
                                _recorder.update { it.copy(elapsedSeconds = nextElapsed) }
                                finishRecording()
                                break
                            } else {
                                _recorder.update {
                                    it.copy(
                                        elapsedSeconds = nextElapsed,
                                        isDimmed = if (shouldAutoDim) true else it.isDimmed,
                                    )
                                }
                            }
                        }

                        if (st.appBlockerEnabled && snap.elapsedSeconds % 3 == 0) {
                            val ctx = getApplication<Application>()
                            val fg = AppBlockerManager.detectForegroundPackage(ctx, 4_000L)
                            if (fg != null && fg != ctx.packageName) {
                                val blocked = st.blockedApps.find { it.isBlocked && it.packageName == fg }
                                if (blocked != null) {
                                    val clk = Formatters.formatHms(snap.elapsedSeconds)
                                    pauseRecording(
                                        reason = "Blocked app (${blocked.appName}) opened · paused at $clk",
                                        blockedAppName = blocked.appName,
                                    )
                                    AppBlockerManager.notifyFocusShieldTriggered(ctx, blocked.appName, clk)
                                }
                            }
                        }
                    }
                    RecordingPhase.PAUSED -> {
                        val nextGrace = (snap.pauseGraceRemainingSeconds - 1).coerceAtLeast(0)
                        if (nextGrace == 0) {
                            finishRecording()
                            break
                        } else {
                            _recorder.update { it.copy(pauseGraceRemainingSeconds = nextGrace) }
                        }
                    }
                }
            }
        }
    }
}
