package com.example.latent.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.latent.ui.components.LatentWordmark
import com.example.latent.ui.theme.GambarinoSerif
import com.example.latent.ui.theme.InstrumentSans
import com.example.latent.ui.theme.LatentColors
import com.example.latent.ui.theme.LatentText

@Composable
fun LoginScreen(
    isSigningIn: Boolean,
    errorMessage: String?,
    onSignInClick: (android.content.Context) -> Unit,
) {
    val context = LocalContext.current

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
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        LatentWordmark(
            fontSizeSp = 28f,
            modifier = Modifier.align(Alignment.TopStart),
        )

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(),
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

            Spacer(Modifier.height(26.dp))
            HorizontalDivider(
                modifier = Modifier.width(44.dp),
                color = LatentColors.BorderStrong,
            )
            Spacer(Modifier.height(26.dp))

            Text(
                text = buildAnnotatedString {
                    append("Your best focus\n")
                    withStyle(SpanStyle(color = LatentColors.Accent)) {
                        append("starts here.")
                    }
                },
                fontFamily = GambarinoSerif,
                fontSize = 46.sp,
                lineHeight = 46.sp,
                color = LatentColors.Paper,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = "Sign in with Google to open your own blank focus canvas. Your sessions, timelapses, streaks, and study groups are stored separately for your account.",
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = LatentColors.Text2,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp),
            )

            if (!errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(18.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = LatentColors.Recording.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, LatentColors.Recording.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                ) {
                    Text(
                        text = errorMessage,
                        fontSize = 13.sp,
                        color = LatentColors.Paper,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Button(
                onClick = { onSignInClick(context) },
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
                    .height(56.dp),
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
            Spacer(Modifier.height(12.dp))
            Text(
                text = "PRIVATE BY DEFAULT · PER-ACCOUNT ISOLATED STORAGE",
                style = LatentText.MonoLabel,
                color = LatentColors.Text3,
                textAlign = TextAlign.Center,
            )
        }
    }
}
