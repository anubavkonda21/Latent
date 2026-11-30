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
import com.example.latent.model.FriendRequest
import com.example.latent.model.PomodoroPhase
import com.example.latent.model.StatsTimeframe
import com.example.latent.model.StickerStyle
import com.example.latent.model.TimerMode
import com.example.latent.model.TimerOverlayStyle
import com.example.latent.model.SessionVisibility
import com.example.latent.security.AuthLockoutTracker
import com.example.latent.security.LatentSecurity
import com.example.latent.util.Formatters
import com.example.latent.util.TimerAlertManager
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
) {
    val isPomodoroBreak: Boolean
        get() = timerMode == TimerMode.POMODORO &&
            phase == RecordingPhase.RECORDING &&
            pomodoroPhase == PomodoroPhase.BREAK

    val isCameraCaptureAllowed: Boolean
        get() = isCameraOn && phase == RecordingPhase.RECORDING && !isPomodoroBreak
}

class LatentViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LatentApplication
    val authManager = app.authManager
    val repository = app.repository

    val currentUser = authManager.currentUser
    val persistedState = repository.state
    val isCheckingOnboarding = repository.isCheckingOnboarding
    val feedSessions = repository.feedSessions
    val liveFriends = repository.liveFriends
    val activeNudge = repository.activeNudge
    val incomingFriendRequests = repository.incomingFriendRequests
    val sentFriendRequests = repository.sentFriendRequests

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
    private val handleAuthLockout = AuthLockoutTracker(application.applicationContext)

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

    fun signInWithHandle(rawHandle: String, passwordChars: CharArray) {
        if (_isSigningIn.value) {
            passwordChars.fill('\u0000')
            return
        }
        val clean = LatentSecurity.normalizeHandle(rawHandle)
        if (clean.length < 3) {
            passwordChars.fill('\u0000')
            _authError.value = "Handle must be at least 3 characters."
            return
        }
        val lockoutSec = handleAuthLockout.remainingLockoutSeconds(clean)
        if (lockoutSec > 0) {
            passwordChars.fill('\u0000')
            _authError.value = "Too many failed attempts for @$clean. Try again in ${lockoutSec}s or tap ← Back."
            return
        }
        if (passwordChars.isEmpty()) {
            _authError.value = "Please enter your password."
            return
        }

        _authError.value = null
        _isSigningIn.value = true
        viewModelScope.launch {
            val derivedSecret = runCatching {
                LatentSecurity.deriveHardenedAuthKey(clean, passwordChars)
            }.getOrElse {
                _isSigningIn.value = false
                _authError.value = "Unable to verify credentials. Check your handle and try again."
                return@launch
            }
            val res = authManager.signInWithHandlePassword(clean, derivedSecret)
            _isSigningIn.value = false
            res.onSuccess {
                handleAuthLockout.recordSuccess(clean)
            }.onFailure { err ->
                val cooldown = handleAuthLockout.recordFailure(clean)
                val base = err.message ?: "Invalid handle or password."
                _authError.value = if (cooldown > 0) "$base (Locked for ${cooldown}s)" else base
            }
        }
    }

    fun createAccountWithHandle(
        rawHandle: String,
        passwordChars: CharArray,
        confirmPasswordChars: CharArray,
    ) {
        if (_isSigningIn.value) {
            passwordChars.fill('\u0000')
            confirmPasswordChars.fill('\u0000')
            return
        }
        val clean = LatentSecurity.normalizeHandle(rawHandle)
        if (clean.length < 3) {
            passwordChars.fill('\u0000')
            confirmPasswordChars.fill('\u0000')
            _authError.value = "Handle must be at least 3 characters."
            return
        }
        val rawStr = String(passwordChars)
        val confirmStr = String(confirmPasswordChars)
        confirmPasswordChars.fill('\u0000')
        val strengthError = LatentSecurity.validateStrongPassword(rawStr)
        if (strengthError != null) {
            passwordChars.fill('\u0000')
            _authError.value = strengthError
            return
        }
        if (rawStr != confirmStr) {
            passwordChars.fill('\u0000')
            _authError.value = "Passwords do not match."
            return
        }

        _authError.value = null
        _isSigningIn.value = true
        viewModelScope.launch {
            val derivedSecret = runCatching {
                LatentSecurity.deriveHardenedAuthKey(clean, passwordChars)
            }.getOrElse {
                _isSigningIn.value = false
                _authError.value = "Unable to verify credentials. Check your handle and try again."
                return@launch
            }
            val res = authManager.createHandlePasswordAccount(clean, derivedSecret) {
                repository.claimUniqueHandle(clean)
            }
            _isSigningIn.value = false
            res.onSuccess {
                handleAuthLockout.recordSuccess(clean)
            }.onFailure { err ->
                _authError.value = err.message ?: "Could not create account for @$clean."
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

    fun addFriendByInput(rawInput: String, onComplete: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val res = repository.addFriendByInput(rawInput)
            onComplete(res)
        }
    }

    fun acceptFriendRequest(req: FriendRequest, onComplete: (Result<String>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.acceptFriendRequest(req)
            onComplete(res)
        }
    }

    fun declineFriendRequest(req: FriendRequest) {
        repository.declineFriendRequest(req)
    }

    fun cancelSentFriendRequest(req: FriendRequest) {
        repository.cancelSentFriendRequest(req)
    }

    suspend fun searchHandles(query: String) = repository.searchHandlesPrefix(query)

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
        val nextOn = !_recorder.value.isCameraOn
        _recorder.update { it.copy(isCameraOn = nextOn) }
        if (!nextOn && _recorder.value.phase == RecordingPhase.RECORDING) {
            pauseRecording(reason = "Camera turned off · session paused")
        }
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
        if (!_recorder.value.isCameraOn) return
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
        val snap = _recorder.value
        if (snap.phase != RecordingPhase.PAUSED) return
        if (!snap.isCameraOn) return
        idleDimSeconds = 0
        _recorder.update {
            it.copy(
                phase = RecordingPhase.RECORDING,
                pauseReasonChip = null,
                blockedAppWarning = null,
            )
        }
        val st = persistedState.value
        val inBreak = snap.timerMode == TimerMode.POMODORO && snap.pomodoroPhase == PomodoroPhase.BREAK
        if (!inBreak) {
            repository.setLiveRecordingStatus(
                true,
                st.selectedTagName,
                System.currentTimeMillis() - snap.elapsedSeconds * 1000L,
            )
        }
    }

    fun skipPomodoroBreak() {
        val snap = _recorder.value
        if (!snap.isPomodoroBreak) return
        val st = persistedState.value
        val nextRound = snap.pomodoroRound + 1
        idleDimSeconds = 0
        _recorder.update {
            it.copy(
                phaseElapsedSeconds = 0,
                pomodoroPhase = PomodoroPhase.FOCUS,
                pomodoroRound = nextRound,
                isDimmed = false,
            )
        }
        if (snap.isCameraOn) {
            repository.setLiveRecordingStatus(
                true,
                st.selectedTagName,
                System.currentTimeMillis() - snap.elapsedSeconds * 1000L,
            )
        }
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
        if (snap.isCameraOn) {
            _studioSession.value = saved
        } else {
            val mins = (finalDuration / 60).coerceAtLeast(1)
            repository.showTransientBanner(st.userHandle, "Focus timer saved (${Formatters.formatHoursMinutes(mins)})")
        }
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

        val isInBreak = snap.timerMode == TimerMode.POMODORO && snap.pomodoroPhase == PomodoroPhase.BREAK
        if (!screenInteractive && (!snap.isCameraOn || isInBreak)) {
            return
        }

        val clockText = Formatters.formatHms(snap.elapsedSeconds)
        pauseRecording(
            reason = "You left Latent · session paused at $clockText",
            blockedAppName = null,
        )
        AppBlockerManager.notifySessionPaused(ctx, clockText)
    }

    fun onAppForegrounded() {
        val snap = _recorder.value
        if (snap.phase == RecordingPhase.RECORDING) {
            _recorder.update { it.copy(blockedAppWarning = null) }
        }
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
        sharedWithFriends: Boolean = (visibility == SessionVisibility.FRIENDS),
        sharedGroupIds: List<String> = emptyList(),
        caption: String,
        lockAfterSave: Boolean = false,
    ) {
        repository.updateSessionEdits(
            sessionId = sessionId,
            stickerStyle = stickerStyle,
            timerOverlayStyle = timerOverlayStyle,
            trimStartFrac = trimStartFrac,
            trimEndFrac = trimEndFrac,
            playbackSpeed = playbackSpeed,
            visibility = visibility,
            sharedWithFriends = sharedWithFriends,
            sharedGroupIds = sharedGroupIds,
            caption = caption,
            lockAfterSave = lockAfterSave,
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
                                idleDimSeconds = 0
                                _recorder.update {
                                    it.copy(
                                        elapsedSeconds = nextTotalElapsed,
                                        phaseElapsedSeconds = 0,
                                        pomodoroPhase = nextPomodoroPhase,
                                        pomodoroRound = nextRound,
                                        isDimmed = false,
                                    )
                                }
                                val appCtx = getApplication<Application>()
                                if (isFocus) {
                                    TimerAlertManager.notifyPomodoroBreakStarting(
                                        context = appCtx,
                                        finishedRound = snap.pomodoroRound,
                                        breakMinutes = st.pomodoroBreakMinutes,
                                    )
                                    repository.setLiveRecordingStatus(false, null, null)
                                } else {
                                    TimerAlertManager.notifyPomodoroBreakFinished(
                                        context = appCtx,
                                        nextRound = nextRound,
                                        focusMinutes = st.pomodoroFocusMinutes,
                                        breakMinutes = st.pomodoroBreakMinutes,
                                    )
                                    if (snap.isCameraOn) {
                                        repository.setLiveRecordingStatus(
                                            true,
                                            st.selectedTagName,
                                            System.currentTimeMillis() - nextTotalElapsed * 1000L,
                                        )
                                    }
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
                                _recorder.update { it.copy(elapsedSeconds = nextElapsed, isDimmed = false) }
                                TimerAlertManager.notifyTimerFinished(
                                    context = getApplication<Application>(),
                                    goalMinutes = st.goalMinutes,
                                )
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
