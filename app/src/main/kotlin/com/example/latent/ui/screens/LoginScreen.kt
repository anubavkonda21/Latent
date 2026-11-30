package com.example.latent.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.latent.security.LatentSecurity
import com.example.latent.ui.components.LatentWordmark
import com.example.latent.ui.theme.GambarinoSerif
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentText

private enum class LoginStep {
    LANDING,
    HANDLE,
    PASSWORD,
}

@Composable
fun LoginScreen(
    isSigningIn: Boolean,
    errorMessage: String?,
    onClearError: () -> Unit,
    onGoogleSignInClick: (android.content.Context) -> Unit,
    onHandleSignIn: (handle: String, password: CharArray) -> Unit,
    onHandleSignUp: (handle: String, password: CharArray, confirmPassword: CharArray) -> Unit,
) {
    val context = LocalContext.current

    var step by remember { mutableStateOf(LoginStep.LANDING) }
    var isCreateAccount by remember { mutableStateOf(false) }
    var handleInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var confirmPasswordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var localValidationError by remember { mutableStateOf<String?>(null) }

    fun navigateBack() {
        onClearError()
        localValidationError = null
        when (step) {
            LoginStep.PASSWORD -> {
                passwordInput = ""
                confirmPasswordInput = ""
                showPassword = false
                step = LoginStep.HANDLE
            }
            LoginStep.HANDLE -> {
                step = LoginStep.LANDING
            }
            LoginStep.LANDING -> Unit
        }
    }

    BackHandler(enabled = step != LoginStep.LANDING) {
        navigateBack()
    }

    val activeError = localValidationError ?: errorMessage

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        LatentColors.Accent.copy(alpha = 0.14f),
                        LatentColors.Bg,
                    ),
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        if (step == LoginStep.LANDING) {
            LatentWordmark(
                fontSizeSp = 28f,
                modifier = Modifier.align(Alignment.TopStart),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(bottom = 120.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "la·tent",
                        fontFamily = GambarinoSerif,
                        fontSize = 30.sp,
                        color = LatentColors.Paper,
                    )
                    Text(
                        text = "/ˈleɪ.tənt/  adj.",
                        style = LatentText.MonoLabel.copy(fontSize = 12.sp),
                        color = LatentColors.Text3,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    text = "present and real, but hidden.",
                    fontFamily = InstrumentSans,
                    fontSize = 15.sp,
                    color = LatentColors.Text2,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(24.dp))
                HorizontalDivider(modifier = Modifier.width(44.dp), color = LatentColors.BorderStrong)
                Spacer(Modifier.height(24.dp))

                Text(
                    text = buildAnnotatedString {
                        append("Your best focus\n")
                        withStyle(SpanStyle(color = LatentColors.Accent)) {
                            append("starts here.")
                        }
                    },
                    fontFamily = GambarinoSerif,
                    fontSize = 44.sp,
                    lineHeight = 44.sp,
                    color = LatentColors.Paper,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(14.dp))

                Text(
                    text = "Sign in with Google or your unique @handle and password. Encrypted locally with hardware-backed AES-256-GCM.",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = LatentColors.Text2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )

                ErrorBanner(activeError)
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        localValidationError = null
                        onGoogleSignInClick(context)
                    },
                    enabled = !isSigningIn,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LatentColors.Accent,
                        contentColor = LatentColors.OnAccent,
                        disabledContainerColor = LatentColors.Control,
                        disabledContentColor = LatentColors.Text2,
                    ),
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                ) {
                    if (isSigningIn) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = LatentColors.Accent,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Signing in...", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    } else {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(LatentColors.OnAccent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "G",
                                fontFamily = InstrumentSans,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = LatentColors.Accent,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Continue with Google",
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        onClearError()
                        localValidationError = null
                        step = LoginStep.HANDLE
                    },
                    enabled = !isSigningIn,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AlternateEmail,
                        contentDescription = null,
                        tint = LatentColors.Accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Login with @handle & password",
                        fontFamily = InstrumentSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = LatentColors.Paper,
                    )
                }

                Text(
                    text = "PRIVATE BY DEFAULT · ENCRYPTED PER-ACCOUNT VAULT",
                    style = LatentText.MonoLabel,
                    color = LatentColors.Text3,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                // Top-left Back button + Wordmark
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = { if (!isSigningIn) navigateBack() },
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(LatentColors.Surface)
                            .border(1.dp, LatentColors.BorderStrong, CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = LatentColors.Paper,
                        )
                    }
                    LatentWordmark(fontSizeSp = 24f)
                }

                Spacer(Modifier.height(28.dp))

                if (step == LoginStep.HANDLE) {
                    Text("HANDLE SIGN-IN", style = LatentText.MonoLabel, color = LatentColors.Text3)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isCreateAccount) "Choose your @handle." else "Enter your @handle.",
                        style = LatentText.DisplaySerif,
                        color = LatentColors.Paper,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (isCreateAccount) {
                            "Pick a unique @handle to register your encrypted Latent account."
                        } else {
                            "Enter the @handle for your account, then tap Okay to enter your password."
                        },
                        fontSize = 14.sp,
                        color = LatentColors.Text2,
                    )

                    Spacer(Modifier.height(18.dp))

                    // Sign In vs Create Account toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(LatentColors.Surface, CircleShape)
                            .border(1.dp, LatentColors.Border, CircleShape)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(false to "Sign In", true to "Create Account").forEach { (createFlag, label) ->
                            val active = isCreateAccount == createFlag
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (active) LatentColors.Paper else androidx.compose.ui.graphics.Color.Transparent)
                                    .clickable {
                                        isCreateAccount = createFlag
                                        onClearError()
                                        localValidationError = null
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = InstrumentSans,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = if (active) LatentColors.Bg else LatentColors.Text2,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    OutlinedTextField(
                        value = handleInput,
                        onValueChange = {
                            handleInput = LatentSecurity.normalizeHandle(it)
                            onClearError()
                            localValidationError = null
                        },
                        label = { Text("User handle") },
                        placeholder = { Text("your_handle", color = LatentColors.Text3) },
                        prefix = { Text("@", color = LatentColors.Accent) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                val clean = LatentSecurity.normalizeHandle(handleInput)
                                if (clean.length < 3) {
                                    localValidationError = "Handle must be at least 3 characters."
                                } else {
                                    handleInput = clean
                                    localValidationError = null
                                    onClearError()
                                    step = LoginStep.PASSWORD
                                }
                            },
                        ),
                        colors = authFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    ErrorBanner(activeError)

                    Spacer(Modifier.height(20.dp))

                    Button(
                        onClick = {
                            val clean = LatentSecurity.normalizeHandle(handleInput)
                            if (clean.length < 3) {
                                localValidationError = "Handle must be at least 3 characters."
                            } else {
                                handleInput = clean
                                localValidationError = null
                                onClearError()
                                step = LoginStep.PASSWORD
                            }
                        },
                        enabled = !isSigningIn,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LatentColors.Accent,
                            contentColor = LatentColors.OnAccent,
                        ),
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                    ) {
                        Text("Okay", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                } else {
                    // STEP 2: Password entry with top-left Back button ready to correct wrong handle
                    Text(
                        text = if (isCreateAccount) "STEP 2 · SET STRONG PASSWORD" else "STEP 2 · VERIFY PASSWORD",
                        style = LatentText.MonoLabel,
                        color = LatentColors.Text3,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "@$handleInput",
                        style = LatentText.DisplaySerif,
                        color = LatentColors.Accent,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Wrong handle? Tap the back button in the top-left corner to edit it.",
                        fontSize = 13.sp,
                        color = LatentColors.Text2,
                    )

                    Spacer(Modifier.height(18.dp))

                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = {
                            passwordInput = it
                            onClearError()
                            localValidationError = null
                        },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showPassword) "Hide password" else "Show password",
                                    tint = LatentColors.Text2,
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = if (isCreateAccount) ImeAction.Next else ImeAction.Done,
                        ),
                        colors = authFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (isCreateAccount) {
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = confirmPasswordInput,
                            onValueChange = {
                                confirmPasswordInput = it
                                onClearError()
                                localValidationError = null
                            },
                            label = { Text("Confirm password") },
                            singleLine = true,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                            colors = authFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Spacer(Modifier.height(10.dp))
                        val status = LatentSecurity.passwordStrength(passwordInput)
                        Text(
                            text = buildString {
                                append(if (status.hasMinLength) "✓ 8+ chars" else "○ 8+ chars")
                                append(" · ")
                                append(if (status.hasUpper && status.hasLower) "✓ Aa" else "○ Aa")
                                append(" · ")
                                append(if (status.hasDigit) "✓ 0-9" else "○ 0-9")
                                append(" · ")
                                append(if (status.hasSymbol) "✓ !@#$" else "○ !@#$")
                            },
                            fontSize = 12.sp,
                            color = if (status.isStrong) LatentColors.Success else LatentColors.Text3,
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LatentColors.Surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, LatentColors.Border, RoundedCornerShape(14.dp)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = LatentColors.Accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "PBKDF2-SHA256 (120k) · TLS · Keystore AES-256-GCM",
                                style = LatentText.MonoLabel.copy(fontSize = 10.sp),
                                color = LatentColors.Text2,
                            )
                        }
                    }

                    ErrorBanner(activeError)

                    Spacer(Modifier.height(18.dp))

                    Button(
                        onClick = {
                            localValidationError = null
                            val passChars = passwordInput.toCharArray()
                            if (isCreateAccount) {
                                val confirmChars = confirmPasswordInput.toCharArray()
                                onHandleSignUp(handleInput, passChars, confirmChars)
                            } else {
                                onHandleSignIn(handleInput, passChars)
                            }
                        },
                        enabled = !isSigningIn && passwordInput.isNotEmpty() &&
                            (!isCreateAccount || confirmPasswordInput.isNotEmpty()),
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
                        if (isSigningIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = LatentColors.OnAccent,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (isCreateAccount) "Creating account..." else "Verifying...",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                            )
                        } else {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isCreateAccount) "Create & Continue" else "Sign In",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun authFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = LatentColors.Accent,
    unfocusedBorderColor = LatentColors.BorderStrong,
    focusedTextColor = LatentColors.Paper,
    unfocusedTextColor = LatentColors.Paper,
    focusedLabelColor = LatentColors.Accent,
    unfocusedLabelColor = LatentColors.Text3,
)

@Composable
private fun ErrorBanner(message: String?) {
    if (message.isNullOrBlank()) return
    Spacer(Modifier.height(14.dp))
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = LatentColors.Recording.copy(alpha = 0.14f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, LatentColors.Recording.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
    ) {
        Text(
            text = message,
            fontSize = 13.sp,
            color = LatentColors.Paper,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(14.dp),
        )
    }
}
