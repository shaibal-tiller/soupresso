package com.soupresso.cashregister.ui.entry

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import com.soupresso.cashregister.data.model.BazarItem
import com.soupresso.cashregister.data.model.BhangtiDenomEntry
import com.soupresso.cashregister.data.model.EditableBazarLine
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.ui.text.style.TextOverflow

internal fun fmtTotal(d: Double): String {
    if (d <= 0) return ""
    val r = Math.round(d * 100.0) / 100.0
    return if (r == r.toLong().toDouble()) r.toLong().toString() else "%.2f".format(r)
}

// Format any Double to at most 2 decimal places for display
internal fun fmt2(d: Double): String {
    val r = Math.round(d * 100.0) / 100.0
    return if (r == r.toLong().toDouble()) r.toLong().toString() else "%.2f".format(r)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun EntryScreen(
    onNavigateToLogin: () -> Unit,
    onOpenDrawer: () -> Unit,
    initialDate: String? = null,
    readOnly: Boolean = false,
    onBack: (() -> Unit)? = null,
    vm: EntryViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    var showDatePicker by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    val shiftDate = { days: Long -> vm.setDate(shiftDateStr(state.date, days)) }
    val activity = LocalContext.current as? android.app.Activity

    LaunchedEffect(initialDate) {
        if (initialDate != null && initialDate != state.date) {
            vm.setDate(initialDate)
        }
    }

    val handleBack: () -> Unit = {
        if (state.isDirty && !readOnly) showDiscardDialog = true
        else if (onBack != null) onBack() else activity?.moveTaskToBack(true)
    }

    BackHandler { handleBack() }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            icon = { Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Unsaved changes") },
            text = { Text("You have unsaved changes for ${dateNice(state.date)}. Save a draft to continue later, or discard.") },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { showDiscardDialog = false },
                    ) { Text("Keep editing") }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            vm.saveDraft()
                            showDiscardDialog = false
                            if (onBack != null) onBack() else activity?.moveTaskToBack(true)
                        },
                    ) { Text("Save draft & leave") }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        onClick = {
                            vm.discardChanges()
                            showDiscardDialog = false
                            if (onBack != null) onBack() else activity?.moveTaskToBack(true)
                        },
                    ) { Text("Discard") }
                }
            },
        )
    }

    LaunchedEffect(state.savedOk) {
        if (state.savedOk) {
            kotlinx.coroutines.delay(1500)
            vm.clearSavedOk()
        }
    }

    if (showDatePicker) {
        SoupressoDatePickerDialog(
            currentDate = state.date,
            onConfirm = { vm.setDate(it); showDatePicker = false },
            onDismiss = { showDatePicker = false },
        )
    }

    Scaffold(
        topBar = {
            SoupressoTopBar(
                title = if (readOnly) "View Entry" else "Daily Entry",
                onMenuClick = if (onBack != null) handleBack else onOpenDrawer,
                menuIcon = if (onBack != null) Icons.Default.ArrowBack else null,
            )
        }
    ) { pad ->
        val appCovering = LocalAppLoadingCovered.current
        if (state.loading && !appCovering) {
            SoupressoLoadingScreen("Loading today's entries…")
            return@Scaffold
        }

        if (state.error != null) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.error!!, color = RedNegative)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { vm.loadEntry(state.date) }) { Text("Retry") }
                }
            }
            return@Scaffold
        }

        NumpadHost(Modifier.padding(pad)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            DateStepHeader(
                state = state,
                onStepClick = { vm.setStep(it) },
                onPrevDay = { shiftDate(-1) },
                onNextDay = { shiftDate(1) },
                onDateClick = { showDatePicker = true },
            )

            // Off-day toggle always visible in step 1; banner on other steps
            if (state.step == WizardStep.BOX_COUNT) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (state.isOffDay) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Mark as Off Day", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        if (state.isOffDay) Text(
                            "Shop closed — no entry required",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                        )
                    }
                    Switch(
                        checked = state.isOffDay,
                        onCheckedChange = { vm.setOffDay(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = BrandGreen, checkedTrackColor = BrandGreenLight)
                    )
                }
            } else if (state.isOffDay) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.EventBusy, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                    Text("Off day — fields are pre-filled as zero", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }

            if (state.pendingDraft != null && !state.isDirty) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.tertiaryContainer)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Draft found for ${dateNice(state.date)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Text(
                            "Continue where you left off",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.7f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { vm.discardDraft() }) {
                            Text("Discard", color = MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                        Button(
                            onClick = { vm.restoreDraft() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary,
                            ),
                        ) { Text("Restore") }
                    }
                }
            }

            val steps = WizardStep.values()
            val stepPager = rememberPagerState(
                initialPage = steps.indexOf(state.step).coerceAtLeast(0)
            ) { steps.size }

            // Guard prevents the step header tap → animateScrollToPage → settledPage → vm.setStep loop
            val scrollingProgrammatically = remember { booleanArrayOf(false) }
            LaunchedEffect(state.step) {
                val idx = steps.indexOf(state.step)
                if (idx >= 0 && stepPager.currentPage != idx) {
                    scrollingProgrammatically[0] = true
                    stepPager.animateScrollToPage(idx)
                    scrollingProgrammatically[0] = false
                }
            }
            LaunchedEffect(stepPager.settledPage) {
                if (!scrollingProgrammatically[0]) {
                    val step = steps[stepPager.settledPage]
                    if (state.step != step) vm.setStep(step)
                }
            }

            Box(Modifier.fillMaxSize()) {
            HorizontalPager(
                state = stepPager,
                modifier = Modifier.fillMaxSize(),
                beyondBoundsPageCount = 1,
            ) { page ->
                val scroll = rememberScrollState()
                Box(Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scroll)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val waiting = steps[page] != WizardStep.BOX_COUNT && (state.backgroundLoading || state.backgroundError != null)
                        if (waiting) BackgroundWaitCard(state, vm) else when (steps[page]) {
                            WizardStep.BOX_COUNT -> BoxCountStep(state, vm)
                            WizardStep.BAZAR -> BazarStep(state, vm)
                            WizardStep.SALES -> SalesStep(state, vm)
                            WizardStep.TALLY -> TallyStep(state, vm, readOnly)
                            WizardStep.BAZAR_ADVANCE -> BazarAdvanceStep(state, vm)
                            WizardStep.BHANGTI -> BhangtiStep(state, vm)
                            WizardStep.REVIEW -> ReviewStep(state, vm, readOnly)
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    // Read-only: absorb taps so no field can be edited, but hand vertical drags to the
                    // page's scroll state so the entry can still be scrolled (horizontal swipes fall
                    // through to the pager).
                    if (readOnly) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .scrollable(
                                    orientation = Orientation.Vertical,
                                    state = rememberScrollableState { delta ->
                                        scroll.dispatchRawDelta(-delta)
                                        delta
                                    },
                                )
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() },
                                    onClick = {},
                                )
                        )
                    }
                }
            }
            } // end Box
        }

        if (state.savedOk) {
            Box(Modifier.fillMaxSize().align(Alignment.BottomCenter), contentAlignment = Alignment.BottomCenter) {
                Snackbar(modifier = Modifier.padding(16.dp), containerColor = GreenPositive) {
                    Text("Entry saved!", color = Color.White)
                }
            }
        }
        } // end NumpadHost
    }
}

@Composable
private fun DateStepHeader(
    state: EntryState,
    onStepClick: (WizardStep) -> Unit,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onDateClick: () -> Unit,
) {
    Column(modifier = Modifier.background(Color.White).fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPrevDay, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.ChevronLeft, contentDescription = "Previous day", tint = BrandGreen)
            }
            OutlinedButton(
                onClick = onDateClick,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.textPrimary),
                border = androidx.compose.foundation.BorderStroke(1.dp, appColors.borderLight),
                modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 1.dp),
            ) {
                Text(dateNice(state.date), style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(onClick = onNextDay, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.ChevronRight, contentDescription = "Next day", tint = BrandGreen)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WizardStep.values().forEachIndexed { idx, step ->
                val isCurrent = step == state.step
                val isDone = step.ordinal < state.step.ordinal
                val stepNum = idx + 1
                val stepLabel = when (step) {
                    WizardStep.BOX_COUNT -> "Box"
                    WizardStep.BAZAR -> "Bazar"
                    WizardStep.SALES -> "Sales"
                    WizardStep.TALLY -> "Tally"
                    WizardStep.BAZAR_ADVANCE -> "Advance"
                    WizardStep.BHANGTI -> "Bhangti"
                    WizardStep.REVIEW -> "Review"
                }
                if (idx > 0) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(1.dp)
                            .background(if (isDone || isCurrent) BrandGreen.copy(alpha = 0.4f) else appColors.borderLight)
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onStepClick(step) },
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(when {
                                isCurrent -> BrandGreen
                                isDone -> BrandGreenLight.copy(alpha = 0.25f)
                                else -> Color.Transparent
                            })
                            .border(1.dp, when {
                                isCurrent -> Color.Transparent
                                isDone -> BrandGreen.copy(alpha = 0.5f)
                                else -> appColors.borderLight
                            }, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isDone) {
                            Icon(Icons.Default.Check, null, modifier = Modifier.size(13.dp), tint = BrandGreen)
                        } else {
                            Text(
                                stepNum.toString(),
                                fontSize = 10.sp,
                                color = if (isCurrent) Color.White else appColors.textTertiary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Text(
                        stepLabel,
                        fontSize = 8.sp,
                        color = if (isCurrent) BrandGreen else appColors.textTertiary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

// ── Step 1: Box Count ─────────────────────────────────────────────────────────

