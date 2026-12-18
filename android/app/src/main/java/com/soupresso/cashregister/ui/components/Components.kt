package com.soupresso.cashregister.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.launch
import com.soupresso.cashregister.R
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.formatTaka
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Provided by SoupressoApp: true while the app-level loading overlay is covering all screens.
// Screens should suppress their own full-screen splash while this is true to avoid a double flash.
val LocalAppLoadingCovered = compositionLocalOf { false }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoupressoTopBar(
    title: String = "Soupresso",
    onMenuClick: () -> Unit,
    menuIcon: ImageVector? = null,
    showLogo: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = {
            when {
                showLogo -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.soupresso_icon),
                        contentDescription = "Soupresso",
                        modifier = Modifier.size(32.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Soupresso", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = BrandGreen)
                }
                else -> Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = appColors.textPrimary)
            }
        },
        navigationIcon = {
            IconButton(onClick = onMenuClick) {
                Icon(menuIcon ?: Icons.Default.Menu, contentDescription = null, tint = appColors.textPrimary)
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.background,
        ),
    )
}

@Composable
fun SoupressoLogo(size: Int = 48) {
    Image(
        painter = painterResource(id = R.drawable.soupresso_icon),
        contentDescription = "Soupresso Logo",
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape),
        contentScale = ContentScale.Crop,
    )
}

@Composable
fun SoupressoCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = containerColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp, pressedElevation = 4.dp),
            content = { Column(modifier = Modifier.padding(16.dp), content = content) }
        )
    } else {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = containerColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            content = { Column(modifier = Modifier.padding(16.dp), content = content) }
        )
    }
}

@Composable
fun CardTitle(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelLarge,
        color = appColors.textSecondary,
        fontSize = 11.sp,
        letterSpacing = 0.05.sp,
        modifier = Modifier.padding(bottom = 12.dp)
    )
}

@Composable
fun CalcRow(
    label: String,
    value: Double,
    isResult: Boolean = false,
    isPositive: Boolean? = null,
    sub: Boolean = false,
) {
    val valueColor = when {
        isPositive == true -> GreenPositive
        isPositive == false -> RedNegative
        else -> if (isResult) appColors.textPrimary else appColors.textSecondary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (isResult) 6.dp else 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = if (isResult) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = if (sub) appColors.textTertiary else if (isResult) appColors.textPrimary else appColors.textSecondary,
            modifier = Modifier
                .weight(1f)
                .padding(start = if (sub) 12.dp else 0.dp)
        )
        Text(
            formatTaka(value),
            style = if (isResult) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = valueColor,
            fontWeight = if (isResult) FontWeight.Bold else FontWeight.Normal,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
        )
    }
}

@Composable
fun KpiCard(label: String, value: String, positive: Boolean? = null, modifier: Modifier = Modifier) {
    val valueColor = when (positive) {
        true -> GreenPositive
        false -> RedNegative
        null -> appColors.textPrimary
    }
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = appColors.textTertiary)
            Spacer(Modifier.height(4.dp))
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                color = valueColor,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
            )
        }
    }
}

@Composable
fun NumberTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = "0",
    isDecimal: Boolean = true,
) {
    val controller = LocalNumpadController.current
    if (controller != null) {
        NumpadTextField(
            value = value,
            onValueChange = onValueChange,
            label = label,
            modifier = modifier,
            enabled = enabled,
            isDecimal = isDecimal,
            placeholder = placeholder,
        )
    } else {
        OutlinedTextField(
            value = value,
            onValueChange = { new ->
                if (new.isEmpty() || new.matches(Regex("^\\d*\\.?\\d*$"))) onValueChange(new)
            },
            label = { Text(label) },
            placeholder = { Text(placeholder, color = appColors.textTertiary) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            enabled = enabled,
            modifier = modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = BrandGreen,
                focusedLabelColor = BrandGreen,
            )
        )
    }
}

@Composable
fun InsightBanner(text: String, type: InsightType = InsightType.Info) {
    val (bg, textColor) = when (type) {
        InsightType.Warning -> Pair(Color(0xFFFFF3E0), AmberWarn)
        InsightType.Error -> Pair(Color(0xFFFFEBEE), RedNegative)
        InsightType.Success -> Pair(Color(0xFFE8F5E9), GreenPositive)
        InsightType.Info -> Pair(Color(0xFFE3F2FD), Color(0xFF1565C0))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(12.dp)
    ) {
        Text(text, color = textColor, style = MaterialTheme.typography.bodyMedium)
    }
}

enum class InsightType { Warning, Error, Success, Info }

@Composable
fun ToggleRow(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val isOn = option == selected
            Button(
                onClick = { onSelect(option) },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isOn) BrandGreen else appColors.bgCard,
                    contentColor = if (isOn) Color.White else appColors.textSecondary
                ),
                contentPadding = PaddingValues(vertical = 8.dp),
                shape = RoundedCornerShape(8.dp),
                elevation = ButtonDefaults.buttonElevation(0.dp)
            ) {
                Text(option, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun SectionDivider(label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 8.dp)
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = appColors.borderLight)
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.bodySmall,
            color = appColors.textTertiary,
            modifier = Modifier.padding(horizontal = 12.dp),
            letterSpacing = 0.05.sp
        )
        HorizontalDivider(modifier = Modifier.weight(1f), color = appColors.borderLight)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoupressoDatePickerDialog(
    currentDate: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val fmt = DateTimeFormatter.ISO_LOCAL_DATE
    val initialMillis = try {
        LocalDate.parse(currentDate, fmt).atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
    } catch (_: Exception) {
        System.currentTimeMillis()
    }
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val millis = pickerState.selectedDateMillis
                if (millis != null) {
                    val date = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate().format(fmt)
                    onConfirm(date)
                } else onDismiss()
            }) { Text("OK", color = BrandGreen) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state = pickerState)
    }
}

@Composable
fun EmptyState(icon: String, title: String, subtitle: String? = null) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(icon, fontSize = 40.sp)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = appColors.textTertiary)
        }
    }
}

// ── Shimmer ───────────────────────────────────────────────────────────────────

@Composable
fun shimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -600f, targetValue = 1400f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "sx",
    )
    val isDark = LocalAppColors.current.textPrimary.red < 0.5f
    val shimmerBase = if (isDark) Color(0xFF1E211A) else Color(0xFFE6DFD3)
    val shimmerHighlight = if (isDark) Color(0xFF2A2E26) else Color(0xFFF3EDE3)
    return Brush.linearGradient(
        colors = listOf(shimmerBase, shimmerHighlight, shimmerBase),
        start = Offset(x, 0f), end = Offset(x + 600f, 300f),
    )
}

@Composable
fun ShimmerBox(modifier: Modifier = Modifier, cornerRadius: Dp = 8.dp) {
    Box(modifier.clip(RoundedCornerShape(cornerRadius)).background(shimmerBrush()))
}

@Composable
fun FullScreenLoading() {
    SoupressoLoadingScreen()
}

// ── Scroll-jump buttons ───────────────────────────────────────────────────────

@Composable
fun ScrollJumpButtons(listState: LazyListState, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()

    // Hide both buttons while the list is in motion — avoids composition conflicts
    // when derivedStateOf re-fires on every scroll frame mid-animation.
    val scrolling by remember { derivedStateOf { listState.isScrollInProgress } }
    val scrolledDown by remember { derivedStateOf { listState.firstVisibleItemIndex > 2 } }
    val notAtBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastIdx = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastIdx in 0 until (total - 1)
        }
    }

    val showGoTop = scrolledDown && !scrolling
    val showGoBottom = notAtBottom && !scrolling

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedVisibility(visible = showGoTop, enter = fadeIn(), exit = fadeOut()) {
            ScrollPill(icon = Icons.Default.KeyboardArrowUp, label = "Top") {
                // instant jump — no animate, so there's no mid-scroll composition race
                scope.launch { listState.scrollToItem(0) }
            }
        }
        AnimatedVisibility(visible = showGoBottom, enter = fadeIn(), exit = fadeOut()) {
            ScrollPill(icon = Icons.Default.KeyboardArrowDown, label = "Bottom") {
                scope.launch {
                    val last = listState.layoutInfo.totalItemsCount - 1
                    if (last >= 0) listState.scrollToItem(last)
                }
            }
        }
    }
}

@Composable
private fun ScrollPill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.90f))
            .border(1.dp, colors.borderLight, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(icon, null, tint = colors.textSecondary, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
        }
    }
}

@Composable
fun FullScreenError(message: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp),
        ) {
            Box(
                Modifier.size(80.dp).clip(CircleShape).background(RedNegative.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.WifiOff, null, tint = RedNegative, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text("Could not load data", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White), shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Try Again")
            }
        }
    }
}
