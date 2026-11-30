package com.example.latent.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.latent.model.FriendProfile
import com.example.latent.ui.LatentViewModel
import com.example.latent.ui.theme.CommitMono
import com.example.latent.ui.theme.GambarinoSerif
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentText
import com.example.latent.util.ReferralLinks

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFriendSheet(
    userHandle: String,
    referralCode: String,
    viewModel: LatentViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Make friends on Latent",
                fontFamily = GambarinoSerif,
                fontSize = 26.sp,
                color = LatentColors.Paper,
            )
            Text(
                text = "Enter a friend's unique referral code (e.g. LAT-7H2K9Q), their @handle, or paste an invite link.",
                fontSize = 14.sp,
                color = LatentColors.Text2,
            )
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    errorMsg = null
                },
                placeholder = { Text("LAT-XXXXXX or @handle", color = LatentColors.Text3) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = LatentColors.Accent,
                    unfocusedBorderColor = LatentColors.BorderStrong,
                    focusedTextColor = LatentColors.Paper,
                    unfocusedTextColor = LatentColors.Paper,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            errorMsg?.let { err ->
                Text(
                    text = err,
                    fontSize = 12.sp,
                    color = LatentColors.Recording,
                )
            }
            Button(
                onClick = {
                    if (isSubmitting) return@Button
                    isSubmitting = true
                    errorMsg = null
                    viewModel.addFriendByInput(input) { res ->
                        isSubmitting = false
                        res.onSuccess { friendHandle ->
                            Toast.makeText(
                                context,
                                "Added @$friendHandle as a friend!",
                                Toast.LENGTH_SHORT,
                            ).show()
                            onDismiss()
                        }.onFailure { err ->
                            errorMsg = err.message ?: "Could not add friend."
                        }
                    }
                },
                enabled = input.isNotBlank() && !isSubmitting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = LatentColors.Accent,
                    contentColor = LatentColors.OnAccent,
                ),
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        color = LatentColors.OnAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add Friend", fontWeight = FontWeight.Bold)
                }
            }

            HorizontalDivider(color = LatentColors.Border)

            Text("YOUR UNIQUE REFERRAL CODE", style = LatentText.MonoLabel, color = LatentColors.Text3)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LatentColors.Control, RoundedCornerShape(16.dp))
                    .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = referralCode.ifBlank { "Generating..." },
                        fontFamily = CommitMono,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = LatentColors.Accent,
                    )
                    Text(
                        text = "Unique to @$userHandle",
                        fontFamily = InstrumentSans,
                        fontSize = 12.sp,
                        color = LatentColors.Text2,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = LatentColors.Surface,
                        modifier = Modifier
                            .border(1.dp, LatentColors.BorderStrong, CircleShape)
                            .clickable(enabled = referralCode.isNotBlank()) {
                                ReferralLinks.copyText(
                                    context,
                                    "Referral Code",
                                    referralCode,
                                    "Referral code $referralCode copied",
                                )
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = LatentColors.Paper, modifier = Modifier.size(14.dp))
                            Text("Copy", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = LatentColors.Paper)
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = LatentColors.Accent,
                        modifier = Modifier.clickable(enabled = referralCode.isNotBlank()) {
                            ReferralLinks.shareInviteLink(context, userHandle, referralCode)
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Rounded.IosShare, contentDescription = "Share link", tint = LatentColors.OnAccent, modifier = Modifier.size(14.dp))
                            Text("Share link", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = LatentColors.OnAccent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReferralShareRow(
    userHandle: String,
    referralCode: String,
    onAddFriendClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LatentColors.Control.copy(alpha = 0.72f), RoundedCornerShape(14.dp))
                .border(1.dp, LatentColors.Border, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("REFERRAL CODE", style = LatentText.MonoLabel, color = LatentColors.Text3)
                Text(
                    text = referralCode.ifBlank { "Generating..." },
                    fontFamily = CommitMono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = LatentColors.Accent,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    shape = CircleShape,
                    color = LatentColors.Surface,
                    modifier = Modifier
                        .border(1.dp, LatentColors.BorderStrong, CircleShape)
                        .clickable(enabled = referralCode.isNotBlank()) {
                            ReferralLinks.copyText(
                                context,
                                "Referral Code",
                                referralCode,
                                "Code $referralCode copied",
                            )
                        },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy referral code",
                        tint = LatentColors.Paper,
                        modifier = Modifier.padding(7.dp).size(14.dp),
                    )
                }
                OutlinedButton(
                    onClick = { ReferralLinks.shareInviteLink(context, userHandle, referralCode) },
                    enabled = referralCode.isNotBlank(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    shape = CircleShape,
                    modifier = Modifier.height(30.dp),
                ) {
                    Icon(Icons.Rounded.IosShare, contentDescription = null, tint = LatentColors.Accent, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Share link", fontSize = 12.sp, color = LatentColors.Paper, fontWeight = FontWeight.SemiBold)
                }
                if (onAddFriendClick != null) {
                    Surface(
                        shape = CircleShape,
                        color = LatentColors.Accent,
                        modifier = Modifier
                            .height(30.dp)
                            .clickable(onClick = onAddFriendClick),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.PersonAdd, contentDescription = null, tint = LatentColors.OnAccent, modifier = Modifier.size(13.dp))
                            Text("Add friend", fontSize = 12.sp, color = LatentColors.OnAccent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RemoveFriendDialog(
    target: FriendProfile?,
    onConfirm: (FriendProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    if (target == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LatentColors.Surface,
        titleContentColor = LatentColors.Paper,
        textContentColor = LatentColors.Text2,
        title = { Text("Remove friend?", fontFamily = GambarinoSerif, fontSize = 22.sp) },
        text = {
            Text(
                "Remove @${target.handle} from your friends? You'll stop seeing each other's Friends-only videos until you reconnect.",
                fontSize = 14.sp,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(target) }) {
                Text("Remove", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LatentColors.Paper)
            }
        },
    )
}
