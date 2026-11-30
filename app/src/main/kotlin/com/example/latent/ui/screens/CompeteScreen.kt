package com.example.latent.ui.screens

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.latent.model.CompetitorMember
import com.example.latent.model.FriendLiveStatus
import com.example.latent.model.FriendProfile
import com.example.latent.model.StudyGroup
import com.example.latent.ui.LatentViewModel
import com.example.latent.ui.RecordingPhase
import com.example.latent.ui.components.AddFriendSheet
import com.example.latent.ui.components.NudgeToastBanner
import com.example.latent.ui.components.RemoveFriendDialog
import com.example.latent.ui.components.UserAvatarBadge
import com.example.latent.ui.theme.CommitMono
import com.example.latent.ui.theme.GambarinoSerif
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentText
import com.example.latent.util.Formatters
import com.example.latent.util.ReferralLinks

@Composable
fun CompeteScreen(
    viewModel: LatentViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val persisted by viewModel.persistedState.collectAsStateWithLifecycle()
    val liveFriends by viewModel.liveFriends.collectAsStateWithLifecycle()
    val recorder by viewModel.recorder.collectAsStateWithLifecycle()
    val activeNudge by viewModel.activeNudge.collectAsStateWithLifecycle()

    var showCreateGroupSheet by remember { mutableStateOf(false) }
    var showJoinGroupSheet by remember { mutableStateOf(false) }
    var showAddFriendSheet by remember { mutableStateOf(false) }
    var deleteGroupTarget by remember { mutableStateOf<StudyGroup?>(null) }
    var removeFriendTarget by remember { mutableStateOf<FriendProfile?>(null) }

    val activeGroup = remember(persisted.groups, persisted.activeGroupId) {
        persisted.groups.find { it.id == persisted.activeGroupId } ?: persisted.groups.firstOrNull()
    }
    val rankedMembers = remember(activeGroup) {
        activeGroup?.members?.sortedByDescending { it.totalHours } ?: emptyList()
    }
    val combinedLive = remember(liveFriends, recorder, persisted) {
        if (recorder.phase == RecordingPhase.RECORDING) {
            listOf(
                FriendLiveStatus(
                    uid = persisted.uid,
                    handle = persisted.userHandle,
                    avatarColorHex = persisted.userAvatarColorHex,
                    tag = persisted.selectedTagName,
                    elapsedSeconds = recorder.elapsedSeconds,
                    isCameraOn = recorder.isCameraOn,
                )
            ) + liveFriends
        } else {
            liveFriends
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(LatentColors.Bg),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column {
                Text("FRIENDS & GROUPS", style = LatentText.MonoLabel, color = LatentColors.Text3)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "See who’s locked in.",
                    style = LatentText.DisplaySerif,
                    color = LatentColors.Paper,
                )
            }
        }

        if (activeNudge != null) {
            item {
                NudgeToastBanner(
                    nudge = activeNudge,
                    onDismiss = { viewModel.repository.dismissNudge() },
                )
            }
        }

        // Live now card
        item {
            LiveNowCard(liveUsers = combinedLive)
        }

        // Make Friends, Share Link & Unique Referral Code card
        item {
            FriendsAndReferralCard(
                userHandle = persisted.userHandle,
                referralCode = persisted.referralCode,
                friends = persisted.friends,
                onAddFriend = { showAddFriendSheet = true },
                onCopyCode = {
                    if (persisted.referralCode.isNotBlank()) {
                        ReferralLinks.copyText(context, "Referral Code", persisted.referralCode)
                        viewModel.repository.showTransientBanner(
                            persisted.userHandle,
                            "Referral code ${persisted.referralCode} copied",
                        )
                    }
                },
                onShareLink = {
                    ReferralLinks.shareInviteLink(context, persisted.userHandle, persisted.referralCode)
                },
                onNudgeFriend = { friend -> viewModel.repository.nudgeFriend(friend) },
                onRemoveFriend = { friend -> removeFriendTarget = friend },
            )
        }

        // Group switcher & actions row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                persisted.groups.forEach { grp ->
                    val selected = grp.id == activeGroup?.id
                    Surface(
                        shape = CircleShape,
                        color = if (selected) LatentColors.Paper else LatentColors.Surface,
                        modifier = Modifier
                            .border(
                                1.dp,
                                if (selected) LatentColors.Paper else LatentColors.Border,
                                CircleShape,
                            )
                            .clickable { viewModel.repository.selectGroup(grp.id) },
                    ) {
                        Text(
                            text = grp.name,
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = if (selected) LatentColors.Bg else LatentColors.Text2,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = LatentColors.Control,
                    modifier = Modifier
                        .border(1.dp, LatentColors.BorderStrong, CircleShape)
                        .clickable { showCreateGroupSheet = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = LatentColors.Accent,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "New group",
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = LatentColors.Accent,
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = LatentColors.Surface,
                    modifier = Modifier
                        .border(1.dp, LatentColors.BorderStrong, CircleShape)
                        .clickable { showJoinGroupSheet = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GroupAdd,
                            contentDescription = null,
                            tint = LatentColors.Paper,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "Join code",
                            fontFamily = InstrumentSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = LatentColors.Paper,
                        )
                    }
                }
            }
        }

        if (activeGroup == null) {
            item {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = LatentColors.Surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, LatentColors.Border, RoundedCornerShape(28.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "No study groups yet",
                            fontFamily = GambarinoSerif,
                            fontSize = 26.sp,
                            color = LatentColors.Paper,
                        )
                        Text(
                            text = "Create a group to generate an invite code or join a friend's group to race weekly focus hours together.",
                            fontSize = 14.sp,
                            color = LatentColors.Text2,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = { showCreateGroupSheet = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LatentColors.Accent,
                                    contentColor = LatentColors.OnAccent,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                shape = CircleShape,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Create group",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            OutlinedButton(
                                onClick = { showJoinGroupSheet = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                shape = CircleShape,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Join code",
                                    color = LatentColors.Paper,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            item {
                StudyGroupCompetitionCard(
                    group = activeGroup,
                    isOwner = activeGroup.ownerUid.isBlank() || activeGroup.ownerUid == persisted.uid,
                    rankedMembers = rankedMembers,
                    onCopyInvite = {
                        ReferralLinks.copyText(context, "Invite Code", activeGroup.inviteCode)
                        viewModel.repository.showTransientBanner(
                            persisted.userHandle,
                            "Invite code ${activeGroup.inviteCode} copied",
                        )
                    },
                    onNudge = { member ->
                        viewModel.repository.nudgeCompetitor(activeGroup.id, member)
                    },
                    onDeleteGroup = { deleteGroupTarget = activeGroup },
                )
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showCreateGroupSheet) {
        CreateGroupSheet(
            onCreate = { name ->
                viewModel.repository.createStudyGroup(name)
                showCreateGroupSheet = false
            },
            onDismiss = { showCreateGroupSheet = false },
        )
    }

    deleteGroupTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteGroupTarget = null },
            containerColor = LatentColors.Surface,
            titleContentColor = LatentColors.Paper,
            textContentColor = LatentColors.Text2,
            title = { Text("Delete study group?", fontFamily = GambarinoSerif, fontSize = 22.sp) },
            text = {
                Text(
                    "This will permanently delete \"${target.name}\" (${target.inviteCode}) and its race leaderboard. This can't be undone.",
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.repository.deleteStudyGroup(target)
                    deleteGroupTarget = null
                }) {
                    Text("Delete", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteGroupTarget = null }) {
                    Text("Cancel", color = LatentColors.Paper)
                }
            },
        )
    }

    if (showJoinGroupSheet) {
        JoinGroupSheet(
            onJoin = { code ->
                viewModel.joinStudyGroupByCode(code) { res ->
                    res.onSuccess { groupName ->
                        Toast.makeText(context, "Joined $groupName", Toast.LENGTH_SHORT).show()
                        showJoinGroupSheet = false
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "Could not join group", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismiss = { showJoinGroupSheet = false },
        )
    }

    if (showAddFriendSheet) {
        AddFriendSheet(
            userHandle = persisted.userHandle,
            referralCode = persisted.referralCode,
            viewModel = viewModel,
            onDismiss = { showAddFriendSheet = false },
        )
    }

    RemoveFriendDialog(
        target = removeFriendTarget,
        onConfirm = { target ->
            viewModel.repository.removeFriend(target.uid)
            removeFriendTarget = null
        },
        onDismiss = { removeFriendTarget = null },
    )
}

@Composable
private fun FriendsAndReferralCard(
    userHandle: String,
    referralCode: String,
    friends: List<FriendProfile>,
    onAddFriend: () -> Unit,
    onCopyCode: () -> Unit,
    onShareLink: () -> Unit,
    onNudgeFriend: (FriendProfile) -> Unit,
    onRemoveFriend: (FriendProfile) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = LatentColors.Surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, LatentColors.Border, RoundedCornerShape(24.dp)),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("FRIENDS · ${friends.size}", style = LatentText.MonoLabel, color = LatentColors.Text3)
                    Text(
                        text = if (friends.isEmpty()) "Invite friends to focus" else "Your focus circle",
                        fontFamily = GambarinoSerif,
                        fontSize = 21.sp,
                        color = LatentColors.Paper,
                    )
                }
            }

            // Primary Make Friends + Share Invite Link action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onAddFriend,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LatentColors.Accent,
                        contentColor = LatentColors.OnAccent,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    shape = CircleShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add friend", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onShareLink,
                    enabled = referralCode.isNotBlank(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    shape = CircleShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.IosShare, contentDescription = null, tint = LatentColors.Accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share link", color = LatentColors.Paper, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                }
            }

            // Unique personal referral code bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LatentColors.Control.copy(alpha = 0.72f), RoundedCornerShape(14.dp))
                    .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(14.dp))
                    .clickable(enabled = referralCode.isNotBlank(), onClick = onCopyCode)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("YOUR UNIQUE REFERRAL CODE", style = LatentText.MonoLabel, color = LatentColors.Text3)
                    Text(
                        text = referralCode.ifBlank { "Generating..." },
                        fontFamily = CommitMono,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = LatentColors.Accent,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy referral code", tint = LatentColors.Text2, modifier = Modifier.size(15.dp))
                    Text("Copy", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = LatentColors.Paper)
                }
            }

            if (friends.isEmpty()) {
                Text(
                    text = "Share your link or referral code with friends so you can see when they're recording live and share Friends-only sessions.",
                    fontSize = 12.sp,
                    color = LatentColors.Text2,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    friends.forEach { friend ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(LatentColors.Bg.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .border(1.dp, LatentColors.Border, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            UserAvatarBadge(
                                handle = friend.handle,
                                colorHex = friend.avatarColorHex,
                                size = 34.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "@${friend.handle}",
                                    fontFamily = InstrumentSans,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = LatentColors.Paper,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (friend.isLive) {
                                        "Live · ${friend.liveTag ?: "Focusing"}"
                                    } else {
                                        "${friend.streakWeeks}d streak"
                                    },
                                    style = LatentText.MonoLabel,
                                    color = if (friend.isLive) Color(0xFF4ADE80) else LatentColors.Text3,
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = LatentColors.Control,
                                modifier = Modifier
                                    .border(1.dp, LatentColors.BorderStrong, CircleShape)
                                    .clickable { onNudgeFriend(friend) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Rounded.Bolt, contentDescription = "Nudge", tint = LatentColors.Accent, modifier = Modifier.size(13.dp))
                                    Text("Nudge", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = LatentColors.Paper)
                                }
                            }
                            IconButton(
                                onClick = { onRemoveFriend(friend) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove friend",
                                    tint = LatentColors.Text3,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveNowCard(liveUsers: List<FriendLiveStatus>) {
    val inf = rememberInfiniteTransition(label = "live_pulse")
    val pulseAlpha by inf.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(950, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = LatentColors.Surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, LatentColors.Border, RoundedCornerShape(24.dp)),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(
                            if (liveUsers.isNotEmpty()) LatentColors.Recording.copy(alpha = pulseAlpha)
                            else LatentColors.Text3
                        )
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    text = "Live now",
                    fontFamily = InstrumentSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = LatentColors.Paper,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${liveUsers.size} locked in",
                    fontSize = 12.sp,
                    color = LatentColors.Text3,
                )
            }

            Spacer(Modifier.height(12.dp))

            if (liveUsers.isEmpty()) {
                Text(
                    text = "Nobody in your groups is recording right now. Start a session on Record to show up live.",
                    fontSize = 13.sp,
                    color = LatentColors.Text3,
                )
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(liveUsers, key = { "${it.uid}_${it.handle}" }) { friend ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = LatentColors.Control,
                            modifier = Modifier.border(1.dp, LatentColors.Border, RoundedCornerShape(16.dp)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                UserAvatarBadge(
                                    handle = friend.handle,
                                    colorHex = friend.avatarColorHex,
                                    size = 36.dp,
                                    isLive = true,
                                )
                                Column {
                                    Text(
                                        text = "@${friend.handle}",
                                        fontFamily = InstrumentSans,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = LatentColors.Paper,
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = Formatters.formatClockCompact(friend.elapsedSeconds),
                                            style = LatentText.MonoClock,
                                            color = LatentColors.Recording,
                                        )
                                        Text(
                                            text = " · ${friend.tag}",
                                            fontSize = 12.sp,
                                            color = LatentColors.Text2,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudyGroupCompetitionCard(
    group: StudyGroup,
    isOwner: Boolean,
    rankedMembers: List<CompetitorMember>,
    onCopyInvite: () -> Unit,
    onNudge: (CompetitorMember) -> Unit,
    onDeleteGroup: () -> Unit,
) {
    val totalGroupHours = remember(rankedMembers) {
        rankedMembers.sumOf { it.totalHours.toDouble() }.toFloat()
    }
    val topTotal = remember(rankedMembers) {
        (rankedMembers.firstOrNull()?.totalHours ?: 0f).coerceAtLeast(0.5f)
    }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = LatentColors.Surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, LatentColors.BorderStrong, RoundedCornerShape(28.dp)),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${group.name} · race",
                        fontFamily = InstrumentSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        color = LatentColors.Paper,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.clickable { onCopyInvite() },
                        ) {
                            Text(
                                text = "${group.dateRangeLabel} · ${group.inviteCode}",
                                style = LatentText.MonoLabel,
                                color = LatentColors.Accent,
                            )
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy invite code",
                                tint = LatentColors.Accent,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                        if (isOwner) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF3A1E1E))
                                    .clickable { onDeleteGroup() },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete study group",
                                    tint = Color(0xFFFF6B6B),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = Formatters.formatHoursFloat(totalGroupHours),
                        fontFamily = GambarinoSerif,
                        fontSize = 30.sp,
                        color = LatentColors.Paper,
                    )
                    Text(
                        text = "together",
                        fontSize = 12.sp,
                        color = LatentColors.Text2,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            GroupRaceLineChart(
                members = rankedMembers.take(6),
                topTotal = topTotal,
            )

            Spacer(Modifier.height(18.dp))

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                rankedMembers.forEachIndexed { index, member ->
                    LeaderboardRow(
                        rank = index + 1,
                        member = member,
                        topTotal = topTotal,
                        onNudge = { onNudge(member) },
                    )
                }
            }

            if (rankedMembers.size <= 1) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Share invite code ${group.inviteCode} so friends can join and race you.",
                    fontSize = 12.sp,
                    color = LatentColors.Text3,
                )
            }
        }
    }
}

@Composable
private fun GroupRaceLineChart(
    members: List<CompetitorMember>,
    topTotal: Float,
) {
    val drawProgress = remember(members) { Animatable(0f) }
    LaunchedEffect(members) {
        drawProgress.snapTo(0f)
        drawProgress.animateTo(1f, tween(durationMillis = 1000))
    }

    val days = listOf("S", "M", "T", "W", "T", "F", "S")

    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(145.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val gridYs = listOf(h * 0.22f, h * 0.48f, h * 0.74f)
                gridYs.forEach { gy ->
                    drawLine(
                        color = Color.White.copy(alpha = 0.06f),
                        start = Offset(0f, gy),
                        end = Offset(w, gy),
                        strokeWidth = 1.dp.toPx(),
                    )
                }

                val pathMeasure = PathMeasure()
                members.forEachIndexed { idx, member ->
                    var acc = 0f
                    val pts = mutableListOf(Offset(0f, h - 6.dp.toPx()))
                    member.dailyHours.forEachIndexed { dayIdx, hrs ->
                        acc += hrs
                        val x = ((dayIdx + 1) / 7f) * (w - 8.dp.toPx())
                        val y = (h - 6.dp.toPx()) - (acc / topTotal) * (h - 16.dp.toPx())
                        pts.add(Offset(x, y))
                    }

                    val fullPath = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 1 until pts.size) {
                            val prev = pts[i - 1]
                            val curr = pts[i]
                            val cx = (prev.x + curr.x) / 2f
                            cubicTo(cx, prev.y, cx, curr.y, curr.x, curr.y)
                        }
                    }

                    val partialPath = Path()
                    pathMeasure.setPath(fullPath, false)
                    pathMeasure.getSegment(0f, pathMeasure.length * drawProgress.value, partialPath, true)

                    val lineColor = when {
                        idx == 0 -> LatentColors.Accent
                        member.isCurrentUser -> Color(0xFFF7F3EA)
                        else -> LatentColors.Paper.copy(
                            alpha = when (idx) {
                                1 -> 0.76f
                                2 -> 0.52f
                                3 -> 0.36f
                                else -> 0.22f
                            }
                        )
                    }

                    drawPath(
                        path = partialPath,
                        color = lineColor,
                        style = Stroke(
                            width = if (idx == 0 || member.isCurrentUser) 2.5.dp.toPx() else 1.8.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )

                    if (drawProgress.value > 0.9f) {
                        val end = pts.last()
                        drawCircle(
                            color = lineColor,
                            radius = if (idx == 0 || member.isCurrentUser) 4.5.dp.toPx() else 3.2.dp.toPx(),
                            center = end,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            days.forEach { d ->
                Text(d, style = LatentText.MonoLabel, color = LatentColors.Text3)
            }
        }
    }
}

@Composable
private fun LeaderboardRow(
    rank: Int,
    member: CompetitorMember,
    topTotal: Float,
    onNudge: () -> Unit,
) {
    val barFraction = (member.totalHours / topTotal).coerceIn(0.06f, 1f)
    val sliceTotal = member.tagBreakdown.sumOf { it.hours.toDouble() }.toFloat().coerceAtLeast(0.01f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (member.isCurrentUser) LatentColors.Control.copy(alpha = 0.7f) else Color.Transparent)
            .padding(horizontal = if (member.isCurrentUser) 8.dp else 2.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$rank",
            style = LatentText.MonoLabel,
            color = if (rank == 1) LatentColors.Accent else LatentColors.Text3,
            modifier = Modifier.width(18.dp),
        )

        UserAvatarBadge(
            handle = member.handle,
            colorHex = member.avatarColorHex,
            size = 32.dp,
            isLive = member.isLive,
        )

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "@${member.handle}",
                    fontFamily = InstrumentSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = LatentColors.Paper,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (member.isCurrentUser) {
                    Surface(
                        shape = CircleShape,
                        color = LatentColors.Accent.copy(alpha = 0.18f),
                    ) {
                        Text(
                            text = "YOU",
                            fontFamily = CommitMono,
                            fontSize = 9.sp,
                            color = LatentColors.Accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                } else if (!member.activeToday) {
                    Surface(
                        shape = CircleShape,
                        color = LatentColors.Control,
                        modifier = Modifier.clickable(enabled = !member.nudgedToday) { onNudge() },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            if (!member.nudgedToday) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = LatentColors.Accent,
                                    modifier = Modifier.size(11.dp),
                                )
                            }
                            Text(
                                text = if (member.nudgedToday) "Nudged ✓" else "Nudge",
                                fontFamily = InstrumentSans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = if (member.nudgedToday) LatentColors.Accent else LatentColors.Paper,
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalFireDepartment,
                        contentDescription = null,
                        tint = LatentColors.Accent.copy(alpha = 0.8f),
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = "${member.streakWeeks}d",
                        style = LatentText.MonoLabel,
                        color = LatentColors.Text3,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            if (member.tagBreakdown.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.12f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(LatentColors.Control),
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth(barFraction)
                        .height(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    member.tagBreakdown.forEach { slice ->
                        val w = (slice.hours / sliceTotal).coerceAtLeast(0.08f)
                        Box(
                            modifier = Modifier
                                .weight(w)
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(slice.colorHex))
                        )
                    }
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Text(
            text = Formatters.formatHoursFloat(member.totalHours),
            fontFamily = GambarinoSerif,
            fontSize = 18.sp,
            color = if (rank == 1) LatentColors.Accent else LatentColors.Paper,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateGroupSheet(
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }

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
            Text("Start a study group", fontFamily = GambarinoSerif, fontSize = 26.sp, color = LatentColors.Paper)
            Text(
                text = "Compete on a weekly cumulative race chart and nudge friends when they fall behind.",
                fontSize = 14.sp,
                color = LatentColors.Text2,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("e.g. Finals Sprint", color = LatentColors.Text3) },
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
                onClick = { if (name.isNotBlank()) onCreate(name) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = LatentColors.Accent,
                    contentColor = LatentColors.OnAccent,
                ),
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text("Create & Generate Invite Code", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JoinGroupSheet(
    onJoin: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var code by remember { mutableStateOf("") }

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
            Text("Join a study group", fontFamily = GambarinoSerif, fontSize = 26.sp, color = LatentColors.Paper)
            Text(
                text = "Enter the invite code shared by a friend (e.g. FIN-482).",
                fontSize = 14.sp,
                color = LatentColors.Text2,
            )
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.uppercase() },
                placeholder = { Text("Invite code", color = LatentColors.Text3) },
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
                onClick = { if (code.isNotBlank()) onJoin(code) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = LatentColors.Accent,
                    contentColor = LatentColors.OnAccent,
                ),
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text("Join Study Group", fontWeight = FontWeight.Bold)
            }
        }
    }
}
