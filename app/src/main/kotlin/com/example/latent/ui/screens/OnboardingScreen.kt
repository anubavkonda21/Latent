package com.example.latent.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.latent.security.LatentSecurity
import com.example.latent.ui.LatentViewModel
import com.example.latent.ui.components.LatentWordmark
import com.example.latent.ui.theme.GambarinoSerif
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    viewModel: LatentViewModel,
) {
    val persisted by viewModel.persistedState.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val isHandleAccount = remember(currentUser?.email) {
        LatentSecurity.isHandleAuthEmail(currentUser?.email)
    }
    val scope = rememberCoroutineScope()

    var fullName by remember(persisted.uid) { mutableStateOf(persisted.fullName.ifBlank { persisted.displayName }) }
    var dateOfBirth by remember(persisted.uid) { mutableStateOf(persisted.dateOfBirth) }
    var handleDraft by remember(persisted.uid) { mutableStateOf(viewModel.repository.normalizeHandle(persisted.userHandle)) }
    var acceptedTerms by remember { mutableStateOf(false) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }
    var isGeneratingHandle by remember { mutableStateOf(false) }
    var isHandleAvailable by remember { mutableStateOf<Boolean?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Live handle availability check (debounced)
    LaunchedEffect(handleDraft) {
        val clean = viewModel.repository.normalizeHandle(handleDraft)
        if (clean.length < 3) {
            isHandleAvailable = null
            return@LaunchedEffect
        }
        isHandleAvailable = null
        delay(300L)
        isHandleAvailable = viewModel.repository.isHandleAvailable(clean)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LatentColors.Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LatentWordmark(fontSizeSp = 28f)

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "COMPLETE YOUR PROFILE",
                style = LatentText.MonoLabel,
                color = LatentColors.Text3,
            )
            Text(
                text = "Claim your identity.",
                style = LatentText.DisplaySerif,
                color = LatentColors.Paper,
            )
            Text(
                text = "Handles are unique and assigned first-come, first-served.",
                fontSize = 14.sp,
                color = LatentColors.Text2,
            )
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = LatentColors.Surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(24.dp)),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = {
                        fullName = it.take(80)
                        errorMessage = null
                    },
                    label = { Text("Full name") },
                    placeholder = { Text("Your name", color = LatentColors.Text3) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LatentColors.Accent,
                        unfocusedBorderColor = LatentColors.BorderStrong,
                        focusedTextColor = LatentColors.Paper,
                        unfocusedTextColor = LatentColors.Paper,
                        focusedLabelColor = LatentColors.Accent,
                        unfocusedLabelColor = LatentColors.Text3,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                // Date of birth selector
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = LatentColors.Control,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(14.dp))
                        .clickable { showDatePicker = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "DATE OF BIRTH",
                                style = LatentText.MonoLabel,
                                color = LatentColors.Text3,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (dateOfBirth.isBlank()) "Tap to select your date of birth" else dateOfBirth,
                                fontFamily = InstrumentSans,
                                fontWeight = FontWeight.Medium,
                                fontSize = 15.sp,
                                color = if (dateOfBirth.isBlank()) LatentColors.Text3 else LatentColors.Paper,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = "Select date of birth",
                            tint = LatentColors.Accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // Unique handle + Random Generator button (locked if already reserved during Handle+Password signup)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isHandleAccount) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = LatentColors.Control,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(14.dp)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text("RESERVED LOGIN HANDLE", style = LatentText.MonoLabel, color = LatentColors.Text3)
                                    Text(
                                        text = "@$handleDraft",
                                        fontFamily = InstrumentSans,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = LatentColors.Accent,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Locked",
                                    tint = LatentColors.Success,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = handleDraft,
                                onValueChange = {
                                    handleDraft = viewModel.repository.normalizeHandle(it)
                                    errorMessage = null
                                },
                                label = { Text("Unique handle (@)") },
                                prefix = { Text("@", color = LatentColors.Accent) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = LatentColors.Accent,
                                    unfocusedBorderColor = LatentColors.BorderStrong,
                                    focusedTextColor = LatentColors.Paper,
                                    unfocusedTextColor = LatentColors.Paper,
                                    focusedLabelColor = LatentColors.Accent,
                                    unfocusedLabelColor = LatentColors.Text3,
                                ),
                                modifier = Modifier.weight(1f),
                            )

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(LatentColors.Control)
                                    .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(14.dp))
                                    .clickable(enabled = !isGeneratingHandle) {
                                        isGeneratingHandle = true
                                        errorMessage = null
                                        scope.launch {
                                            handleDraft = viewModel.repository.generateUniqueHandle()
                                            isGeneratingHandle = false
                                        }
                                    },
                            ) {
                                if (isGeneratingHandle) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = LatentColors.Accent,
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Casino,
                                        contentDescription = "Generate random handle",
                                        tint = LatentColors.Accent,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }

                        val availabilityText = when {
                            handleDraft.length < 3 -> "At least 3 characters (letters, numbers, . or _)"
                            isHandleAvailable == true -> "@$handleDraft is available"
                            isHandleAvailable == false -> "@$handleDraft is already taken"
                            else -> "Checking availability..."
                        }
                        val availabilityColor = when {
                            isHandleAvailable == true -> LatentColors.Success
                            isHandleAvailable == false -> LatentColors.Recording
                            else -> LatentColors.Text3
                        }
                        Text(
                            text = availabilityText,
                            fontSize = 12.sp,
                            color = availabilityColor,
                        )
                    }
                }
            }
        }

        // Terms & Conditions checkbox + link
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = acceptedTerms,
                onCheckedChange = {
                    acceptedTerms = it
                    errorMessage = null
                },
                colors = CheckboxDefaults.colors(
                    checkedColor = LatentColors.Accent,
                    checkmarkColor = LatentColors.OnAccent,
                    uncheckedColor = LatentColors.Text2,
                ),
            )
            Spacer(Modifier.width(4.dp))
            val termsLabel = buildAnnotatedString {
                withStyle(SpanStyle(color = LatentColors.Text2)) {
                    append("I agree to the ")
                }
                withStyle(
                    SpanStyle(
                        color = LatentColors.Accent,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline,
                    )
                ) {
                    append("Terms & Conditions")
                }
            }
            Text(
                text = termsLabel,
                fontSize = 14.sp,
                modifier = Modifier
                    .weight(1f)
                    .clickable { showTermsDialog = true },
            )
        }

        if (errorMessage != null) {
            Text(
                text = errorMessage ?: "",
                fontSize = 13.sp,
                color = LatentColors.Recording,
            )
        }

        val canSubmit = fullName.trim().length >= 2 &&
            dateOfBirth.isNotBlank() &&
            handleDraft.length >= 3 &&
            acceptedTerms &&
            !isSubmitting

        Button(
            onClick = {
                isSubmitting = true
                errorMessage = null
                scope.launch {
                    val res = viewModel.repository.completeOnboarding(
                        fullName = fullName,
                        dateOfBirth = dateOfBirth,
                        rawHandle = handleDraft,
                        acceptedTerms = acceptedTerms,
                    )
                    isSubmitting = false
                    res.onFailure { err ->
                        errorMessage = err.message ?: "Could not finish setup. Please try again."
                    }
                }
            },
            enabled = canSubmit,
            colors = ButtonDefaults.buttonColors(
                containerColor = LatentColors.Accent,
                contentColor = LatentColors.OnAccent,
                disabledContainerColor = LatentColors.Control,
                disabledContentColor = LatentColors.Text3,
            ),
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
        ) {
            if (isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = LatentColors.OnAccent,
                    strokeWidth = 2.dp,
                )
            } else {
                Text(
                    text = "Get Started",
                    fontFamily = InstrumentSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
            }
        }
    }

    if (showDatePicker) {
        val todayMs = remember { System.currentTimeMillis() }
        val pickerState = rememberDatePickerState(
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayMs
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            colors = DatePickerDefaults.colors(containerColor = LatentColors.Surface),
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            dateOfBirth = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
                        }
                        showDatePicker = false
                    },
                ) {
                    Text("Confirm", color = LatentColors.Accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel", color = LatentColors.Paper)
                }
            },
        ) {
            DatePicker(
                state = pickerState,
                colors = DatePickerDefaults.colors(
                    containerColor = LatentColors.Surface,
                    titleContentColor = LatentColors.Paper,
                    headlineContentColor = LatentColors.Paper,
                    weekdayContentColor = LatentColors.Text2,
                    dayContentColor = LatentColors.Paper,
                    selectedDayContainerColor = LatentColors.Accent,
                    selectedDayContentColor = LatentColors.OnAccent,
                    todayDateBorderColor = LatentColors.Accent,
                    todayContentColor = LatentColors.Accent,
                ),
            )
        }
    }

    if (showTermsDialog) {
        TermsAndConditionsDialog(
            onAccept = {
                acceptedTerms = true
                showTermsDialog = false
            },
            onDismiss = { showTermsDialog = false },
        )
    }
}

@Composable
fun TermsAndConditionsDialog(
    onAccept: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LatentColors.Surface,
        titleContentColor = LatentColors.Paper,
        textContentColor = LatentColors.Text2,
        title = {
            Text(
                text = "Terms & Conditions",
                fontFamily = GambarinoSerif,
                fontSize = 24.sp,
                color = LatentColors.Paper,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Welcome to Latent. By creating an account and using the app, you agree to the following:",
                    fontSize = 13.sp,
                    color = LatentColors.Paper,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "1. Account & Unique Handles\nYour Google Sign-In details, name, date of birth, and unique @handle are used solely to identify your profile within Latent. Handles are allocated strictly on a first-come, first-served basis.",
                    fontSize = 13.sp,
                )
                Text(
                    text = "2. Local Video Storage & Privacy\nCaptured timelapse frames remain stored privately on your device inside Latent's sandboxed storage unless you choose to export an MP4 to your Gallery or share it externally. Session metadata (tags, duration, streaks, captions) syncs securely per user via Firebase Firestore.",
                    fontSize = 13.sp,
                )
                Text(
                    text = "3. Honest Clock & Fair Competition\nStudy groups and leaderboards rely on honest focus sessions. Switching away from Latent pauses active timers automatically. Do not attempt to falsify session durations or manipulate leaderboards.",
                    fontSize = 13.sp,
                )
                Text(
                    text = "4. Community Conduct\nKeep comments, captions, and study group names respectful. Harassment, spam, or abusive content is not permitted, and you can delete your own sessions or study groups at any time.",
                    fontSize = 13.sp,
                )
                Text(
                    text = "5. Camera & Device Responsibility\nRecording requires your explicit camera toggle and permission. Turning the camera off immediately releases camera hardware and prevents recording.",
                    fontSize = 13.sp,
                )
            }
        },
        confirmButton = {
            if (onAccept != null) {
                TextButton(onClick = onAccept) {
                    Text("Agree & Close", color = LatentColors.Accent, fontWeight = FontWeight.Bold)
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Close", color = LatentColors.Accent, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = if (onAccept != null) {
            {
                TextButton(onClick = onDismiss) {
                    Text("Close", color = LatentColors.Paper)
                }
            }
        } else null,
    )
}
