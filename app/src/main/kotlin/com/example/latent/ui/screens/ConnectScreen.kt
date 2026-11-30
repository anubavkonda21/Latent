package com.example.latent.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.latent.model.FriendProfile
import com.example.latent.model.UserSearchHit
import com.example.latent.ui.LatentViewModel
import com.example.latent.ui.components.ReferralShareRow
import com.example.latent.ui.components.RemoveFriendDialog
import com.example.latent.ui.components.UserAvatarBadge
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentText
import com.example.latent.util.ReferralLinks
import kotlinx.coroutines.delay

@Composable
fun ConnectScreen(
    viewModel: LatentViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val persisted by viewModel.persistedState.collectAsStateWithLifecycle()
    val incomingRequests by viewModel.incomingFriendRequests.collectAsStateWithLifecycle()
    val sentRequests by viewModel.sentFriendRequests.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<UserSearchHit>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var connectingTarget by remember { mutableStateOf<String?>(null) }
    var removeFriendTarget by remember { mutableStateOf<FriendProfile?>(null) }

    val friendUids = remember(persisted.friends) { persisted.friends.map { it.uid }.toSet() }
    val incomingByUid = remember(incomingRequests) { incomingRequests.associateBy { it.fromUid } }
    val sentByUid = remember(sentRequests) { sentRequests.associateBy { it.toUid } }
    val extractedCode = remember(searchQuery) { ReferralLinks.extractReferralCode(searchQuery) }

    LaunchedEffect(searchQuery) {
        if (extractedCode != null) {
            searchResults = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        delay(220L)
        searchResults = viewModel.searchHandles(searchQuery)
        isSearching = false
    }

    fun connectByInput(input: String, trackingKey: String) {
        if (connectingTarget != null) return
        connectingTarget = trackingKey
        viewModel.addFriendByInput(input) { res ->
            connectingTarget = null
            res.onSuccess { statusMsg ->
                Toast.makeText(context, statusMsg, Toast.LENGTH_SHORT).show()
                if (extractedCode != null) searchQuery = ""
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "Could not send request", Toast.LENGTH_LONG).show()
            }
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
                Text("DISCOVER & CONNECT", style = LatentText.MonoLabel, color = LatentColors.Text3)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Connect",
                    style = LatentText.DisplaySerif,
                    color = LatentColors.Paper,
                )
            }
        }

        // Search by @handle OR paste referral code / link
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search @handle or paste LAT-XXXXXX code", color = LatentColors.Text3) },
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = LatentColors.Text2)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = LatentColors.Text3)
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LatentColors.Accent,
                        unfocusedBorderColor = LatentColors.BorderStrong,
                        focusedTextColor = LatentColors.Paper,
                        unfocusedTextColor = LatentColors.Paper,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (extractedCode != null) {
                    Button(
                        onClick = { connectByInput(extractedCode, extractedCode) },
                        enabled = connectingTarget == null,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LatentColors.Accent,
                            contentColor = LatentColors.OnAccent,
                        ),
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (connectingTarget == extractedCode) {
                            CircularProgressIndicator(
                                color = LatentColors.OnAccent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                        } else {
                            Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Send request via code $extractedCode", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Incoming 2-way friend requests (Instagram-style accept / decline)
        if (incomingRequests.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = LatentColors.Surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, LatentColors.Accent.copy(alpha = 0.45f), RoundedCornerShape(24.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "FRIEND REQUESTS · ${incomingRequests.size}",
                            style = LatentText.MonoLabel,
                            color = LatentColors.Accent,
                        )
                        incomingRequests.forEach { req ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(LatentColors.Bg.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                    .border(1.dp, LatentColors.Border, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                UserAvatarBadge(
                                    handle = req.fromHandle,
                                    colorHex = req.fromAvatarColorHex,
                                    size = 36.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "@${req.fromHandle}",
                                        fontFamily = InstrumentSans,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = LatentColors.Paper,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Wants to share study feeds",
                                        fontSize = 11.sp,
                                        color = LatentColors.Text3,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = LatentColors.Control,
                                        modifier = Modifier
                                            .border(1.dp, LatentColors.BorderStrong, CircleShape)
                                            .clickable { viewModel.declineFriendRequest(req) },
                                    ) {
                                        Box(modifier = Modifier.padding(8.dp)) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = "Decline",
                                                tint = LatentColors.Text2,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = LatentColors.Accent,
                                        modifier = Modifier.clickable(enabled = connectingTarget == null) {
                                            connectingTarget = req.fromUid
                                            viewModel.acceptFriendRequest(req) { res ->
                                                connectingTarget = null
                                                res.onSuccess { msg ->
                                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                }.onFailure { err ->
                                                    Toast.makeText(context, err.message ?: "Could not accept", Toast.LENGTH_LONG).show()
                                                }
                                            }
                                        },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            if (connectingTarget == req.fromUid) {
                                                CircularProgressIndicator(
                                                    color = LatentColors.OnAccent,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(13.dp),
                                                )
                                            } else {
                                                Icon(Icons.Rounded.Check, contentDescription = null, tint = LatentColors.OnAccent, modifier = Modifier.size(14.dp))
                                                Text("Accept", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = LatentColors.OnAccent)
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

        // People Search / Directory
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = LatentColors.Surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, LatentColors.Border, RoundedCornerShape(24.dp)),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (searchQuery.isBlank()) "PEOPLE ON LATENT" else "SEARCH RESULTS",
                            style = LatentText.MonoLabel,
                            color = LatentColors.Text3,
                        )
                        if (isSearching) {
                            CircularProgressIndicator(
                                color = LatentColors.Accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }

                    if (!isSearching && searchResults.isEmpty() && extractedCode == null) {
                        Text(
                            text = if (searchQuery.isBlank()) {
                                "No other users discovered yet. Share your referral link so friends can join!"
                            } else {
                                "No handles matching \"${searchQuery.trim()}\"."
                            },
                            fontSize = 13.sp,
                            color = LatentColors.Text2,
                        )
                    } else {
                        searchResults.forEach { hit ->
                            val isFriend = hit.uid in friendUids
                            val existingFriend = if (isFriend) persisted.friends.find { it.uid == hit.uid } else null
                            val incomingReq = incomingByUid[hit.uid]
                            val sentReq = sentByUid[hit.uid]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(LatentColors.Bg.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                    .border(1.dp, LatentColors.Border, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                UserAvatarBadge(
                                    handle = hit.handle,
                                    colorHex = existingFriend?.avatarColorHex ?: incomingReq?.fromAvatarColorHex ?: 0xFFE8C95F,
                                    size = 36.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "@${hit.handle}",
                                        fontFamily = InstrumentSans,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = LatentColors.Paper,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = when {
                                            isFriend -> "Connected · Shares Friends feed"
                                            incomingReq != null -> "Sent you a friend request"
                                            sentReq != null -> "Requested · Waiting to accept"
                                            else -> "Tap Request to connect"
                                        },
                                        fontSize = 11.sp,
                                        color = when {
                                            isFriend -> Color(0xFF4ADE80)
                                            incomingReq != null -> LatentColors.Accent
                                            else -> LatentColors.Text3
                                        },
                                    )
                                }
                                when {
                                    isFriend && existingFriend != null -> {
                                        Surface(
                                            shape = CircleShape,
                                            color = LatentColors.Control,
                                            modifier = Modifier
                                                .border(1.dp, Color(0xFFFF6B6B).copy(alpha = 0.4f), CircleShape)
                                                .clickable { removeFriendTarget = existingFriend },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Icon(Icons.Rounded.PersonRemove, contentDescription = null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(14.dp))
                                                Text("Remove", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFF6B6B))
                                            }
                                        }
                                    }
                                    incomingReq != null -> {
                                        Surface(
                                            shape = CircleShape,
                                            color = LatentColors.Accent,
                                            modifier = Modifier.clickable(enabled = connectingTarget == null) {
                                                connectingTarget = hit.uid
                                                viewModel.acceptFriendRequest(incomingReq) { res ->
                                                    connectingTarget = null
                                                    res.onSuccess { msg ->
                                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                    }.onFailure { err ->
                                                        Toast.makeText(context, err.message ?: "Could not accept", Toast.LENGTH_LONG).show()
                                                    }
                                                }
                                            },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                if (connectingTarget == hit.uid) {
                                                    CircularProgressIndicator(
                                                        color = LatentColors.OnAccent,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(13.dp),
                                                    )
                                                } else {
                                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = LatentColors.OnAccent, modifier = Modifier.size(14.dp))
                                                    Text("Accept", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = LatentColors.OnAccent)
                                                }
                                            }
                                        }
                                    }
                                    sentReq != null -> {
                                        Surface(
                                            shape = CircleShape,
                                            color = LatentColors.Control,
                                            modifier = Modifier
                                                .border(1.dp, LatentColors.BorderStrong, CircleShape)
                                                .clickable { viewModel.cancelSentFriendRequest(sentReq) },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = LatentColors.Text2, modifier = Modifier.size(14.dp))
                                                Text("Requested", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = LatentColors.Text2)
                                            }
                                        }
                                    }
                                    else -> {
                                        Surface(
                                            shape = CircleShape,
                                            color = LatentColors.Accent,
                                            modifier = Modifier.clickable(enabled = connectingTarget == null) {
                                                connectByInput(hit.handle, hit.uid)
                                            },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                if (connectingTarget == hit.uid) {
                                                    CircularProgressIndicator(
                                                        color = LatentColors.OnAccent,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(13.dp),
                                                    )
                                                } else {
                                                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, tint = LatentColors.OnAccent, modifier = Modifier.size(14.dp))
                                                    Text("Request", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = LatentColors.OnAccent)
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
        }

        // Your unique referral code + share link bar
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = LatentColors.Surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, LatentColors.Border, RoundedCornerShape(22.dp)),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("INVITE FRIENDS", style = LatentText.MonoLabel, color = LatentColors.Text3)
                    ReferralShareRow(
                        userHandle = persisted.userHandle,
                        referralCode = persisted.referralCode,
                    )
                }
            }
        }

        // Connected Friends list with explicit Remove button
        item {
            Text(
                text = "CONNECTED FRIENDS · ${persisted.friends.size}",
                style = LatentText.MonoLabel,
                color = LatentColors.Text3,
            )
        }

        if (persisted.friends.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = LatentColors.Surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, LatentColors.Border, RoundedCornerShape(20.dp)),
                ) {
                    Text(
                        text = "No friends connected yet. Search a @handle above or share your referral link to start sharing focus sessions!",
                        fontSize = 13.sp,
                        color = LatentColors.Text2,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
        } else {
            items(persisted.friends, key = { it.uid }) { friend ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = LatentColors.Surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, LatentColors.Border, RoundedCornerShape(18.dp)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box {
                            UserAvatarBadge(
                                handle = friend.handle,
                                colorHex = friend.avatarColorHex,
                                size = 40.dp,
                            )
                            if (friend.isLive) {
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .align(Alignment.BottomEnd)
                                        .background(Color(0xFF4ADE80), CircleShape)
                                        .border(2.dp, LatentColors.Surface, CircleShape),
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "@${friend.handle}",
                                fontFamily = InstrumentSans,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = LatentColors.Paper,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (friend.isLive) "Live · ${friend.liveTag ?: "Focusing"}" else "${friend.streakWeeks}d streak",
                                style = LatentText.MonoLabel,
                                color = if (friend.isLive) Color(0xFF4ADE80) else LatentColors.Text3,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = LatentColors.Control,
                                modifier = Modifier
                                    .border(1.dp, LatentColors.BorderStrong, CircleShape)
                                    .clickable { viewModel.repository.nudgeFriend(friend) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Rounded.Bolt, contentDescription = "Nudge", tint = LatentColors.Accent, modifier = Modifier.size(14.dp))
                                    Text("Nudge", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = LatentColors.Paper)
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF3A1E1E),
                                modifier = Modifier
                                    .border(1.dp, Color(0xFFFF6B6B).copy(alpha = 0.35f), CircleShape)
                                    .clickable { removeFriendTarget = friend },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Rounded.PersonRemove, contentDescription = "Remove friend", tint = Color(0xFFFF6B6B), modifier = Modifier.size(14.dp))
                                    Text("Remove", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFF6B6B))
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    RemoveFriendDialog(
        target = removeFriendTarget,
        onConfirm = { target ->
            viewModel.repository.removeFriend(target.uid)
            removeFriendTarget = null
            Toast.makeText(context, "Removed @${target.handle}", Toast.LENGTH_SHORT).show()
        },
        onDismiss = { removeFriendTarget = null },
    )
}
