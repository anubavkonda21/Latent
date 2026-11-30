package com.example.latent.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.latent.security.LatentSecurity
import com.example.latent.ui.LatentViewModel
import com.example.latent.ui.components.ReferralShareRow
import com.example.latent.ui.components.UserAvatarBadge
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentText

@Composable
fun SettingsAndBlockerScreen(
    viewModel: LatentViewModel,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val persisted by viewModel.persistedState.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()

    var showTermsDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(LatentColors.Bg)
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("ACCOUNT & RULES", style = LatentText.MonoLabel, color = LatentColors.Text3)
                    Text(
                        text = "Settings",
                        style = LatentText.DisplaySerif.copy(fontSize = 28.sp),
                        color = LatentColors.Paper,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(12.dp))
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(LatentColors.Surface),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = LatentColors.Paper)
                }
            }
        }

        // Google Account Card + Sign out
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = LatentColors.Surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(22.dp)),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("YOUR ACCOUNT", style = LatentText.MonoLabel, color = LatentColors.Text3)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UserAvatarBadge(
                            handle = persisted.userHandle,
                            colorHex = persisted.userAvatarColorHex,
                            size = 44.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = persisted.fullName.ifBlank { currentUser?.displayName.orEmpty() }
                                    .ifBlank { "@${persisted.userHandle}" },
                                fontFamily = InstrumentSans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = LatentColors.Paper,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = "@${persisted.userHandle}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = LatentColors.Accent,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Permanent handle",
                                    tint = LatentColors.Text3,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                            val shownEmail = currentUser?.email?.takeUnless { LatentSecurity.isHandleAuthEmail(it) }
                                ?: persisted.email.takeUnless { LatentSecurity.isHandleAuthEmail(it) }
                                ?: "Encrypted handle login"
                            Text(
                                text = shownEmail.ifBlank { "Encrypted handle login" },
                                fontSize = 12.sp,
                                color = LatentColors.Text2,
                            )
                            if (persisted.dateOfBirth.isNotBlank()) {
                                Text(
                                    text = "DOB: ${persisted.dateOfBirth}",
                                    style = LatentText.MonoLabel,
                                    color = LatentColors.Text3,
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            viewModel.signOut(context)
                            onClose()
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            tint = LatentColors.Recording,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Sign out & switch account",
                            color = LatentColors.Recording,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        // Referral Code & Friend Connect Card
        item {
            var friendCodeInput by remember { mutableStateOf("") }
            var friendCodeStatus by remember { mutableStateOf<String?>(null) }
            var friendCodeIsError by remember { mutableStateOf(false) }
            var isConnecting by remember { mutableStateOf(false) }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = LatentColors.Surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(22.dp)),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("REFERRAL CODE & FRIENDS", style = LatentText.MonoLabel, color = LatentColors.Text3)
                    ReferralShareRow(
                        userHandle = persisted.userHandle,
                        referralCode = persisted.referralCode,
                    )
                    Text(
                        text = "Enter a friend's referral code",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = LatentColors.Paper,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = friendCodeInput,
                            onValueChange = {
                                friendCodeInput = it.uppercase()
                                friendCodeStatus = null
                            },
                            placeholder = { Text("LAT-XXXXXX or @handle", color = LatentColors.Text3) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = LatentColors.Accent,
                                unfocusedBorderColor = LatentColors.BorderStrong,
                                focusedTextColor = LatentColors.Paper,
                                unfocusedTextColor = LatentColors.Paper,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                if (isConnecting) return@Button
                                isConnecting = true
                                friendCodeStatus = null
                                viewModel.addFriendByInput(friendCodeInput) { res ->
                                    isConnecting = false
                                    res.onSuccess { friendHandle ->
                                        friendCodeInput = ""
                                        friendCodeIsError = false
                                        friendCodeStatus = "Connected with @$friendHandle!"
                                        Toast.makeText(context, "Added @$friendHandle", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        friendCodeIsError = true
                                        friendCodeStatus = err.message ?: "Invalid referral code."
                                    }
                                }
                            },
                            enabled = friendCodeInput.isNotBlank() && !isConnecting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LatentColors.Accent,
                                contentColor = LatentColors.OnAccent,
                            ),
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(
                                    color = LatentColors.OnAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                            } else {
                                Icon(Icons.Rounded.PersonAdd, contentDescription = "Connect", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    friendCodeStatus?.let { msg ->
                        Text(
                            text = msg,
                            fontSize = 12.sp,
                            color = if (friendCodeIsError) LatentColors.Recording else LatentColors.Accent,
                        )
                    }
                }
            }
        }

        // Focus Rules Card
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = LatentColors.Surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(22.dp)),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("FOCUS RULES", style = LatentText.MonoLabel, color = LatentColors.Text3)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Automatic screen dimming", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = LatentColors.Paper)
                            Text("Dims hardware screen brightness after 12s while recording", fontSize = 12.sp, color = LatentColors.Text2)
                        }
                        Switch(
                            checked = persisted.autoDimEnabled,
                            onCheckedChange = { viewModel.repository.updateSettings(autoDimEnabled = it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = LatentColors.OnAccent, checkedTrackColor = LatentColors.Accent),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Honest clock on app switch", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = LatentColors.Paper)
                            Text("Switch out of Latent and your timer pauses immediately", fontSize = 12.sp, color = LatentColors.Text2)
                        }
                        Switch(
                            checked = persisted.pauseOnAppSwitch,
                            onCheckedChange = { viewModel.repository.updateSettings(pauseOnAppSwitch = it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = LatentColors.OnAccent, checkedTrackColor = LatentColors.Accent),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Pomodoro rounds", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = LatentColors.Paper)
                            Text("${persisted.pomodoroFocusMinutes}m focus / ${persisted.pomodoroBreakMinutes}m break", fontSize = 12.sp, color = LatentColors.Text2)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(25 to 5, 50 to 10).forEach { (f, b) ->
                                val active = persisted.pomodoroFocusMinutes == f
                                Surface(
                                    shape = CircleShape,
                                    color = if (active) LatentColors.Accent else LatentColors.Control,
                                    modifier = Modifier.clickable {
                                        viewModel.repository.updateSettings(pomodoroFocusMinutes = f, pomodoroBreakMinutes = b)
                                    },
                                ) {
                                    Text(
                                        text = "$f/$b",
                                        style = LatentText.MonoLabel,
                                        color = if (active) LatentColors.OnAccent else LatentColors.Paper,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    TextButton(
                        onClick = { showTermsDialog = true },
                        modifier = Modifier.align(Alignment.Start),
                    ) {
                        Text(
                            text = "View Terms & Conditions",
                            fontSize = 13.sp,
                            color = LatentColors.Accent,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showTermsDialog) {
        TermsAndConditionsDialog(onDismiss = { showTermsDialog = false })
    }
}
