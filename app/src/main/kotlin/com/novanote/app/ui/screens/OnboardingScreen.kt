package com.novanote.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.novanote.app.ui.components.NovaPillButton
import com.novanote.app.ui.theme.NovaColors
import com.novanote.app.ui.theme.NovaTheme

@Composable
fun OnboardingScreen(
    onNext: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    appName: String = "Nova",
) {
    Box(modifier.fillMaxSize().background(NovaColors.Ink)) {
        // Sunrise gradient that burns down into the dark lower half.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color(0xFFFFD98F),
                        0.22f to Color(0xFFFF9A3D),
                        0.45f to Color(0xFFB84A1C),
                        0.66f to Color(0xFF1A0C08),
                        1f to NovaColors.Ink,
                    ),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    colors = listOf(Color(0x66FFF3D6), Color.Transparent),
                    radius = 900f,
                ),
            ),
        )

        Column(
            Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(Color.White))
                Text(appName, style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = buildAnnotatedString {
                    append("Less ")
                    withStyle(SpanStyle(color = NovaColors.Ember)) { append("Reading,") }
                    append(" More Learning")
                },
                style = MaterialTheme.typography.displayLarge,
                color = Color.White,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Organize, summarize, and test in one place.",
                style = MaterialTheme.typography.bodyMedium,
                color = NovaColors.TextSecondary,
            )
            Spacer(Modifier.height(32.dp))
            NovaPillButton("Next", onClick = onNext, modifier = Modifier.fillMaxWidth())
            Text(
                "Skip",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onSkip)
                    .padding(vertical = 16.dp),
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun OnboardingPreview() = NovaTheme { OnboardingScreen({}, {}) }
