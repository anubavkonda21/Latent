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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.latent.model.FocusSession
import com.example.latent.model.SessionVisibility
import com.example.latent.ui.LatentViewModel
import com.example.latent.ui.components.AddFriendSheet
import com.example.latent.ui.components.TimelapsePlaybackSurface
import com.example.latent.ui.components.UserAvatarBadge
import com.example.latent.ui.theme.GambarinoSerif
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentText
import com.example.latent.util.Formatters
import com.example.latent.util.ReferralLinks

private enum class FeedFilter(val label: String) {
    ALL("All"),
    GROUP("Study group"),
    FRIENDS("Friends"),
}

@Composable
fun FeedScreen(
    viewModel: LatentViewModel,
    modifier: Modifier = Modifier,
) {
    val allFeed by viewModel.feedSessions.collectAsStateWithLifecycle()
    val persisted by viewModel.persistedState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentUserUid = persisted.uid
    var filter by remember { mutableStateOf(FeedFilter.ALL) }
    var commentsTarget by remember { mutableStateOf<FocusSession?>(null) }
    var deleteTarget by remember { mutableStateOf<FocusSession?>(null) }
    var showAddFriendSheet by remember { mutableStateOf(false) }

    val visibleSessions = remember(allFeed, filter) {
        allFeed.filter {
            when (filter) {
                FeedFilter.ALL -> it.visibility != SessionVisibility.PRIVATE || it.sharesWithFriends() || it.sharesWithGroups()
                FeedFilter.GROUP -> it.sharesWithGroups()
                FeedFilter.FRIENDS -> it.sharesWithFriends()
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(LatentColors.Bg),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("WITNESSED EFFORT", style = LatentText.MonoLabel, color = LatentColors.Text3)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Home feed",
                            style = LatentText.DisplaySerif,
                            color = LatentColors.Paper,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = LatentColors.Control,
                            modifier = Modifier
                                .border(1.dp, LatentColors.BorderStrong, CircleShape)
                                .clickable(enabled = persisted.referralCode.isNotBlank()) {
                                    ReferralLinks.shareInviteLink(context, persisted.userHandle, persisted.referralCode)
                                },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.IosShare,
                                contentDescription = "Share invite link",
                                tint = LatentColors.Paper,
                                modifier = Modifier.padding(9.dp).size(17.dp),
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = LatentColors.Accent,
                            modifier = Modifier.clickable { showAddFriendSheet = true },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PersonAdd,
                                    contentDescription = null,
                                    tint = LatentColors.OnAccent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Add friend",
                                    fontFamily = InstrumentSans,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = LatentColors.OnAccent,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FeedFilter.entries.forEach { item ->
                        val active = filter == item
                        Surface(
                            shape = CircleShape,
                            color = if (active) LatentColors.Paper else LatentColors.Surface,
                            modifier = Modifier
                                .border(1.dp, if (active) LatentColors.Paper else LatentColors.Border, CircleShape)
                                .clickable { filter = item },
                        ) {
                            Text(
                                text = item.label,
                                fontFamily = InstrumentSans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = if (active) LatentColors.Bg else LatentColors.Text2,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
        }

        if (visibleSessions.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = LatentColors.Surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, LatentColors.Border, RoundedCornerShape(26.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Nothing shared here yet",
                            fontFamily = GambarinoSerif,
                            fontSize = 24.sp,
                            color = LatentColors.Paper,
                        )
                        Text(
                            text = "Complete a focus session with Friends or Study group visibility, add friends with a referral code, or join a group in Compete.",
                            fontSize = 14.sp,
                            color = LatentColors.Text2,
                            textAlign = TextAlign.Center,
                        )
                        if (filter == FeedFilter.FRIENDS || persisted.friends.isEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { showAddFriendSheet = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = LatentColors.Accent,
                                        contentColor = LatentColors.OnAccent,
                                    ),
                                    shape = CircleShape,
                                ) {
                                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Make friends", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = LatentColors.Control,
                                    modifier = Modifier
                                        .border(1.dp, LatentColors.BorderStrong, CircleShape)
                                        .clickable(enabled = persisted.referralCode.isNotBlank()) {
                                            ReferralLinks.shareInviteLink(context, persisted.userHandle, persisted.referralCode)
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(Icons.Rounded.IosShare, contentDescription = null, tint = LatentColors.Accent, modifier = Modifier.size(15.dp))
                                        Text("Share link", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = LatentColors.Paper)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            items(visibleSessions, key = { it.id }) { session ->
                FeedSessionCard(
                    session = session,
                    isOwned = session.userUid == currentUserUid,
                    onToggleKudos = { viewModel.repository.toggleKudos(session) },
                    onOpenComments = { commentsTarget = session },
                    onDelete = { deleteTarget = session },
                )
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showAddFriendSheet) {
        AddFriendSheet(
            userHandle = persisted.userHandle,
            referralCode = persisted.referralCode,
            viewModel = viewModel,
            onDismiss = { showAddFriendSheet = false },
        )
    }

    commentsTarget?.let { target ->
        val fresh = allFeed.find { it.id == target.id } ?: target
        CommentsBottomSheet(
            session = fresh,
            onSendComment = { text -> viewModel.repository.addComment(fresh, text) },
            onDismiss = { commentsTarget = null },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = LatentColors.Surface,
            titleContentColor = LatentColors.Paper,
            textContentColor = LatentColors.Text2,
            title = { Text("Delete session?", fontFamily = GambarinoSerif, fontSize = 22.sp) },
            text = {
                Text(
                    "This will permanently remove this ${target.tag} session (${Formatters.formatHoursMinutes((target.durationSeconds / 60).coerceAtLeast(1))}) from your history and feed. This can't be undone.",
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.repository.deleteSession(target)
                    deleteTarget = null
                }) {
                    Text("Delete", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", color = LatentColors.Paper)
                }
            },
        )
    }
}

@Composable
private fun FeedSessionCard(
    session: FocusSession,
    isOwned: Boolean,
    onToggleKudos: () -> Unit,
    onOpenComments: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = LatentColors.Surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, LatentColors.Border, RoundedCornerShape(26.dp)),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UserAvatarBadge(
                    handle = session.userHandle,
                    colorHex = session.avatarColorHex,
                    size = 38.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "@${session.userHandle}",
                        fontFamily = InstrumentSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = LatentColors.Paper,
                    )
                    Text(
                        text = session.dateLabel,
                        style = LatentText.MonoLabel,
                        color = LatentColors.Text3,
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = Color(session.tagColorHex).copy(alpha = 0.16f),
                    modifier = Modifier.border(1.dp, Color(session.tagColorHex).copy(alpha = 0.45f), CircleShape),
                ) {
                    Text(
                        text = "${session.tag} · ${Formatters.formatHoursMinutes((session.durationSeconds / 60).coerceAtLeast(1))}",
                        fontFamily = InstrumentSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = LatentColors.Paper,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            TimelapsePlaybackSurface(
                session = session,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(9f / 12.5f),
            )

            if (session.caption.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = session.caption,
                    fontSize = 14.sp,
                    color = LatentColors.Text2,
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (session.hasUserKudos) LatentColors.Accent.copy(alpha = 0.16f) else LatentColors.Control,
                    modifier = Modifier
                        .border(
                            1.dp,
                            if (session.hasUserKudos) LatentColors.Accent else LatentColors.Border,
                            CircleShape,
                        )
                        .clickable { onToggleKudos() },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (session.hasUserKudos) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Kudos",
                            tint = if (session.hasUserKudos) LatentColors.Accent else LatentColors.Text2,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "${session.kudosCount} Kudos",
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = if (session.hasUserKudos) LatentColors.Accent else LatentColors.Paper,
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = LatentColors.Control,
                    modifier = Modifier
                        .border(1.dp, LatentColors.Border, CircleShape)
                        .clickable { onOpenComments() },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChatBubbleOutline,
                            contentDescription = "Comments",
                            tint = LatentColors.Text2,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "${session.comments.size}",
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = LatentColors.Paper,
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                if (isOwned) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF3A1E1E)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete session",
                            tint = Color(0xFFFF6B6B),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommentsBottomSheet(
    session: FocusSession,
    onSendComment: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf("") }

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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Comments on @${session.userHandle}’s session",
                fontFamily = GambarinoSerif,
                fontSize = 24.sp,
                color = LatentColors.Paper,
            )

            if (session.comments.isEmpty()) {
                Text(
                    text = "No comments yet. Send some encouragement!",
                    fontSize = 14.sp,
                    color = LatentColors.Text3,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    session.comments.forEach { comment ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = LatentColors.Control,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "@${comment.authorHandle}",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = LatentColors.Accent,
                                    )
                                    Text(
                                        text = comment.timestampLabel,
                                        style = LatentText.MonoLabel,
                                        color = LatentColors.Text3,
                                    )
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = comment.text,
                                    fontSize = 14.sp,
                                    color = LatentColors.Paper,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Say something nice...", color = LatentColors.Text3) },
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
                    onClick = {
                        if (draft.isNotBlank()) {
                            onSendComment(draft)
                            draft = ""
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(LatentColors.Accent),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send comment",
                        tint = LatentColors.OnAccent,
                    )
                }
            }
        }
    }
}
