package com.example.latent.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.latent.blocker.AppBlockerManager
import com.example.latent.ui.LatentViewModel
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

    var handleDraft by remember(persisted.userHandle) { mutableStateOf(persisted.userHandle) }
    var hasUsageStats by remember { mutableStateOf(AppBlockerManager.hasUsageStatsPermission(context)) }
    val installedApps = remember { AppBlockerManager.queryInstalledUserApps(context) }

    val mergedApps = remember(persisted.blockedApps, installedApps) {
        val known = persisted.blockedApps.associateBy { it.packageName }.toMutableMap()
        installedApps.forEach { app ->
            if (!known.containsKey(app.packageName)) {
                known[app.packageName] = com.example.latent.model.BlockedAppConfig(
                    packageName = app.packageName,
                    appName = app.label,
                    isBlocked = false,
                )
            }
        }
        known.values.sortedWith(compareByDescending<com.example.latent.model.BlockedAppConfig> { it.isBlocked }.thenBy { it.appName })
    }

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
                Column {
                    Text("ACCOUNT & RULES", style = LatentText.MonoLabel, color = LatentColors.Text3)
                    Text("Settings & App Blocker", style = LatentText.DisplaySerif, color = LatentColors.Paper)
                }
                IconButton(
                    onClick = {
                        viewModel.repository.updateSettings(userHandle = handleDraft)
                        onClose()
                    },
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
                    Text("GOOGLE ACCOUNT", style = LatentText.MonoLabel, color = LatentColors.Text3)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UserAvatarBadge(
                            handle = persisted.userHandle,
                            colorHex = persisted.userAvatarColorHex,
                            size = 44.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentUser?.displayName?.ifBlank { "@${persisted.userHandle}" } ?: "@${persisted.userHandle}",
                                fontFamily = InstrumentSans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = LatentColors.Paper,
                            )
                            Text(
                                text = currentUser?.email ?: persisted.email,
                                fontSize = 13.sp,
                                color = LatentColors.Text2,
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            onClose()
                            viewModel.signOut(context)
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
                        Text("Sign out & switch Google account", color = LatentColors.Recording, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Profile Handle & Pomodoro
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = LatentColors.Surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, LatentColors.Border, RoundedCornerShape(22.dp)),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("YOUR PROFILE", style = LatentText.MonoLabel, color = LatentColors.Text3)
                    OutlinedTextField(
                        value = handleDraft,
                        onValueChange = { handleDraft = it },
                        label = { Text("Handle (@)", color = LatentColors.Text2) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LatentColors.Accent,
                            unfocusedBorderColor = LatentColors.BorderStrong,
                            focusedTextColor = LatentColors.Paper,
                            unfocusedTextColor = LatentColors.Paper,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { viewModel.repository.updateSettings(userHandle = handleDraft) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LatentColors.Control,
                            contentColor = LatentColors.Paper,
                        ),
                        shape = CircleShape,
                    ) {
                        Text("Save handle", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Automatic screen dimming", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = LatentColors.Paper)
                            Text("Dims screen after 12s to save ~50% battery", fontSize = 12.sp, color = LatentColors.Text2)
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
                            Text("Switch apps and the timer pauses automatically", fontSize = 12.sp, color = LatentColors.Text2)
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
                }
            }
        }

        // Distracting App Blocker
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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = LatentColors.Accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Distracting app blocker", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = LatentColors.Paper)
                            Text("Pick the apps that pull you away while recording", fontSize = 12.sp, color = LatentColors.Text2)
                        }
                        Switch(
                            checked = persisted.appBlockerEnabled,
                            onCheckedChange = { viewModel.repository.updateSettings(appBlockerEnabled = it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = LatentColors.OnAccent, checkedTrackColor = LatentColors.Accent),
                        )
                    }

                    if (!hasUsageStats) {
                        Button(
                            onClick = {
                                AppBlockerManager.openUsageStatsSettings(context)
                                hasUsageStats = AppBlockerManager.hasUsageStatsPermission(context)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LatentColors.Accent,
                                contentColor = LatentColors.OnAccent,
                            ),
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Grant Usage Access for Live Shield", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    } else {
                        Text(
                            text = "USAGE ACCESS GRANTED · FOCUS SHIELD ACTIVE",
                            style = LatentText.MonoLabel,
                            color = LatentColors.Success,
                        )
                    }
                }
            }
        }

        items(mergedApps, key = { it.packageName }) { app ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = LatentColors.Surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, LatentColors.Border, RoundedCornerShape(16.dp))
                    .clickable { viewModel.repository.toggleBlockedApp(app.packageName, app.appName) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = app.appName,
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = LatentColors.Paper,
                        )
                        Text(
                            text = app.packageName,
                            style = LatentText.MonoLabel,
                            color = LatentColors.Text3,
                        )
                    }
                    Switch(
                        checked = app.isBlocked,
                        onCheckedChange = { viewModel.repository.toggleBlockedApp(app.packageName, app.appName) },
                        colors = SwitchDefaults.colors(checkedThumbColor = LatentColors.OnAccent, checkedTrackColor = LatentColors.Accent),
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
