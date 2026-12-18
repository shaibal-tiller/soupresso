package com.soupresso.cashregister.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.indication
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soupresso.cashregister.ui.theme.*
import kotlinx.coroutines.delay

// ── Data model ───────────────────────────────────────────────────────────────

data class NumpadFieldRef(
    val value: String,
    val onChange: (String) -> Unit,
    val isDecimal: Boolean = true,
    val label: String = "",
)

// ── Controller ───────────────────────────────────────────────────────────────

class NumpadController {
    // LinkedHashMap preserves insertion order → registration order = visual order
    private val registry = LinkedHashMap<Any, () -> NumpadFieldRef>()

    var activeKey by mutableStateOf<Any?>(null)
        private set

    val isActive: Boolean get() = activeKey != null

    val activeField: NumpadFieldRef? get() = activeKey?.let { registry[it]?.invoke() }

    // Called each recomposition to keep the ref fresh (via SideEffect in NumpadTextField)
    fun updateRef(key: Any, getRef: () -> NumpadFieldRef) {
        registry[key] = getRef
    }

    fun unregister(key: Any) {
        if (activeKey == key) activeKey = null
        registry.remove(key)
    }

    fun activate(key: Any) {
        activeKey = key
    }

    fun dismiss() {
        activeKey = null
    }

    private fun orderedKeys() = registry.keys.toList()

    val hasPrev: Boolean
        get() {
            val keys = orderedKeys()
            val idx = keys.indexOf(activeKey)
            return idx > 0
        }

    val hasNext: Boolean
        get() {
            val keys = orderedKeys()
            val idx = keys.indexOf(activeKey)
            return idx in 0 until keys.size - 1
        }

    fun prev() {
        val keys = orderedKeys()
        val idx = keys.indexOf(activeKey)
        if (idx > 0) activeKey = keys[idx - 1]
    }

    fun next() {
        val keys = orderedKeys()
        val idx = keys.indexOf(activeKey)
        if (idx in 0 until keys.size - 1) activeKey = keys[idx + 1] else dismiss()
    }

    fun append(char: String) {
        val field = activeField ?: return
        val current = field.value
        val new = when {
            char == "." && !field.isDecimal -> return
            char == "." && current.contains(".") -> return
            char == "." && current.isEmpty() -> "0."
            current == "0" && char.all { it.isDigit() } -> char
            else -> current + char
        }
        field.onChange(new)
    }

    fun backspace() {
        val field = activeField ?: return
        val current = field.value
        if (current.isNotEmpty()) field.onChange(current.dropLast(1))
    }

    fun clear() { val f = activeField; f?.onChange?.invoke("") }
}

@Composable
fun rememberNumpadController() = remember { NumpadController() }

val LocalNumpadController = compositionLocalOf<NumpadController?> { null }

// ── NumpadHost ────────────────────────────────────────────────────────────────
// Wrap a screen's content (the Scaffold pad content) with this to enable numpad.

@Composable
fun NumpadHost(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val controller = rememberNumpadController()
    // Back button closes the keypad instead of navigating away
    BackHandler(enabled = controller.isActive) { controller.dismiss() }
    CompositionLocalProvider(LocalNumpadController provides controller) {
        Box(modifier = modifier.fillMaxSize()) {
            content()
            AnimatedVisibility(
                visible = controller.isActive,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it }),
            ) {
                NumpadPanel(controller = controller)
            }
        }
    }
}

// ── NumpadPanel ───────────────────────────────────────────────────────────────

@Composable
fun NumpadPanel(controller: NumpadController) {
    val view = LocalView.current
    val field = controller.activeField
    val colors = LocalAppColors.current

    fun haptic() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .padding(bottom = 8.dp),
    ) {
        // Value preview bar
        if (field != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(field.label, style = MaterialTheme.typography.labelMedium, color = colors.textTertiary)
                Text(
                    if (field.value.isEmpty()) "—" else field.value,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = if (field.value.isEmpty()) colors.textTertiary else BrandGreen,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
        }

        Spacer(Modifier.height(4.dp))

        // Key grid
        val keyRows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf(".", "0", "⌫"),
        )

        keyRows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                row.forEach { key ->
                    val isDecimalKey = key == "."
                    val isBackspace = key == "⌫"
                    val disabled = isDecimalKey && field?.isDecimal == false

                    NumpadKey(
                        label = key,
                        isBackspace = isBackspace,
                        disabled = disabled,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptic()
                            when {
                                isBackspace -> controller.backspace()
                                else -> controller.append(key)
                            }
                        },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        // Prev / Next / Done row
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Clear
            OutlinedButton(
                onClick = { haptic(); controller.clear() },
                modifier = Modifier.weight(1f).height(48.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)),
            ) {
                Text("C", style = MaterialTheme.typography.labelLarge)
            }

            // Prev
            FilledTonalButton(
                onClick = { haptic(); controller.prev() },
                enabled = controller.hasPrev,
                modifier = Modifier.weight(1f).height(48.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = BrandGreen.copy(alpha = 0.1f), contentColor = BrandGreen),
            ) {
                Icon(Icons.Default.ArrowBack, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Prev", style = MaterialTheme.typography.labelMedium)
            }

            // Next / Done
            Button(
                onClick = { haptic(); controller.next() },
                modifier = Modifier.weight(1f).height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
            ) {
                Text(if (controller.hasNext) "Next" else "Done", style = MaterialTheme.typography.labelMedium)
                if (controller.hasNext) {
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Default.ArrowForward, null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun NumpadKey(
    label: String,
    isBackspace: Boolean,
    disabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current

    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    disabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    isBackspace -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
            )
            .clickable(
                enabled = !disabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isBackspace) {
            Icon(
                Icons.Default.Backspace,
                null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
            )
        } else {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                color = if (disabled) colors.textTertiary else colors.textPrimary,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

// ── NumpadTextField ───────────────────────────────────────────────────────────
// Drop-in for OutlinedTextField where only numbers are allowed.
// Automatically hooks into LocalNumpadController when available.

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NumpadTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isDecimal: Boolean = true,
    placeholder: String = "0",
) {
    val controller = LocalNumpadController.current
    val key = remember { Any() }
    val isActive = controller?.activeKey == key

    SideEffect {
        controller?.updateRef(key) { NumpadFieldRef(value, onValueChange, isDecimal, label) }
    }
    DisposableEffect(controller) { onDispose { controller?.unregister(key) } }

    // Scroll the field above the numpad when it becomes active
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(isActive) {
        if (isActive) {
            delay(80) // wait for numpad animation to start
            bringIntoViewRequester.bringIntoView()
        }
    }

    val appColors = LocalAppColors.current
    Box(
        modifier = modifier
            .bringIntoViewRequester(bringIntoViewRequester)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                enabled = enabled && controller != null,
                onClick = { controller?.activate(key) },
            )
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            label = { Text(label) },
            placeholder = { Text(placeholder, color = appColors.textTertiary) },
            singleLine = true,
            enabled = false,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                disabledTextColor = if (isActive) appColors.textPrimary else appColors.textPrimary,
                disabledBorderColor = if (isActive) BrandGreen else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                disabledLabelColor = if (isActive) BrandGreen else appColors.textSecondary,
                disabledPlaceholderColor = appColors.textTertiary,
                disabledContainerColor = if (isActive) BrandGreen.copy(alpha = 0.04f) else Color.Transparent,
                disabledLeadingIconColor = appColors.textTertiary,
                disabledTrailingIconColor = appColors.textTertiary,
            ),
        )
        // Active indicator bar at bottom of field
        if (isActive) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(2.dp)
                    .padding(horizontal = 1.dp)
                    .background(BrandGreen, RoundedCornerShape(1.dp))
            )
        }
    }
}
