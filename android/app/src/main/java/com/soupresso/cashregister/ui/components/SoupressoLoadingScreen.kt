package com.soupresso.cashregister.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soupresso.cashregister.R
import com.soupresso.cashregister.ui.theme.*
import kotlinx.coroutines.delay

private val LOADING_MESSAGES = listOf(
    "Preparing your menu", "Counting today's sales", "Tallying the register",
    "Balancing the books", "Stirring the pot", "Warming up the kitchen",
    "Pouring the soup", "Checking cash in hand", "Serving fresh data",
    "Adding up the numbers", "Taking inventory", "Brewing the numbers",
    "Seasoning the data", "Dishing out the stats", "Heating up the dashboard",
    "Reviewing the accounts", "Organizing the receipts", "Fetching today's tally",
    "Setting the table", "Checking the bazar list", "Skimming the ledger",
    "Stirring the accounts", "Peeling the data layers", "Chopping the numbers",
    "Firing up the register", "Simmering the stats", "Plating the figures",
    "Counting every taka", "Boiling down the data", "Whisking the reports",
    "Ladling out the profits", "Marinating the margins", "Toasting the totals",
)

@Composable
fun SoupressoLoadingScreen(message: String = remember { LOADING_MESSAGES.random() }) {
    val infinite = rememberInfiniteTransition(label = "loading")

    // Logo breathing pulse — use graphicsLayer so clip stays at layout size
    val logoScale by infinite.animateFloat(
        initialValue = 0.93f, targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            tween(900, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
        ),
        label = "logoScale",
    )

    // Staggered food emoji bounce
    val foods = listOf("🥣", "🍲", "🫕", "🥗", "🍜")
    val offsets = foods.indices.map { i ->
        infinite.animateFloat(
            initialValue = 0f, targetValue = -12f,
            animationSpec = infiniteRepeatable(
                animation = tween(500, delayMillis = i * 110, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "food_$i",
        ).value
    }

    // Animated dots
    var dotCount by remember { mutableIntStateOf(1) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(400)
            dotCount = (dotCount % 3) + 1
        }
    }

    // Simulated progress
    var progress by remember { mutableFloatStateOf(0f) }
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(300, easing = LinearEasing),
        label = "progress",
    )
    LaunchedEffect(Unit) {
        repeat(70) { delay(20); progress = (it + 1) / 100f }
        repeat(20) { delay(100); progress = 0.70f + (it + 1) / 100f }
    }

    // Use theme-aware colors so dark mode is readable
    val logoBg = MaterialTheme.colorScheme.primary           // BrandGreenLight in dark, BrandGreen in light
    val titleColor = MaterialTheme.colorScheme.primary
    val progressColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val pctColor = MaterialTheme.colorScheme.onSurfaceVariant
    val msgColor = MaterialTheme.colorScheme.onBackground

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Logo circle with proper graphicsLayer scale so clip is not affected
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .clip(CircleShape)
                    .background(logoBg)
                    .graphicsLayer { scaleX = logoScale; scaleY = logoScale },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.soupresso_icon),
                    contentDescription = "Soupresso",
                    modifier = Modifier.size(68.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
            }

            Text(
                "Soupresso",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = titleColor,
            )

            // Food emoji row
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                foods.forEachIndexed { i, food ->
                    Text(
                        food,
                        fontSize = 28.sp,
                        modifier = Modifier.offset(y = offsets[i].dp),
                    )
                }
            }

            // Progress bar + percentage
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .width(180.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    color = progressColor,
                    trackColor = trackColor,
                )
                Text(
                    "${(animatedProgress * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = pctColor,
                )
            }

            Text(
                message + ".".repeat(dotCount),
                style = MaterialTheme.typography.bodyMedium,
                color = msgColor,
            )
        }
    }
}
