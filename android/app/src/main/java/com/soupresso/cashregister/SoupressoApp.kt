package com.soupresso.cashregister

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.soupresso.cashregister.data.api.ApiClient
import com.soupresso.cashregister.ui.components.LocalAppLoadingCovered
import com.soupresso.cashregister.ui.components.SoupressoLoadingScreen
import com.soupresso.cashregister.ui.bazarItems.BazarItemsScreen
import com.soupresso.cashregister.ui.calendar.CalendarScreen
import com.soupresso.cashregister.ui.cashInHand.CashInHandScreen
import com.soupresso.cashregister.ui.dashboard.DashboardScreen
import com.soupresso.cashregister.ui.entry.EntryListScreen
import com.soupresso.cashregister.ui.entry.EntryMode
import com.soupresso.cashregister.ui.entry.EntryScreen
import com.soupresso.cashregister.ui.home.HomeScreen
import com.soupresso.cashregister.ui.expenses.ExpensesScreen
import com.soupresso.cashregister.ui.history.HistoryScreen
import com.soupresso.cashregister.ui.investments.InvestmentsScreen
import com.soupresso.cashregister.ui.login.LoginScreen
import com.soupresso.cashregister.ui.products.ProductsScreen
import com.soupresso.cashregister.ui.salesTally.SalesTallyScreen
import com.soupresso.cashregister.ui.tasks.TasksScreen
import com.soupresso.cashregister.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class NavItem(val route: String, val label: String, val icon: ImageVector)

object Routes {
    const val LOGIN = "login"
    const val HOME = "home"
    const val ENTRY = "entry"
    const val DASHBOARD = "dashboard"
    const val HISTORY = "history"
    const val TASKS = "tasks"
    const val CASH_IN_HAND = "cash_in_hand"
    const val EXPENSES = "expenses"
    const val INVESTMENTS = "investments"
    const val SALES_TALLY = "sales_tally"
    const val BAZAR_ITEMS = "bazar_items"
    const val CALENDAR = "calendar"
    const val PRODUCTS = "products"
}

val BOTTOM_TABS = listOf(
    NavItem(Routes.HOME, "Home", Icons.Default.Home),
    NavItem(Routes.ENTRY, "Entry", Icons.Default.Assignment),
    NavItem(Routes.DASHBOARD, "Dashboard", Icons.Default.BarChart),
    NavItem(Routes.CASH_IN_HAND, "Cash", Icons.Default.AccountBalance),
    NavItem(Routes.SALES_TALLY, "Tally", Icons.Default.Storefront),
)

val DRAWER_OVERLAY_ITEMS = listOf(
    NavItem(Routes.HISTORY, "History", Icons.Default.Receipt),
    NavItem(Routes.EXPENSES, "Expenses", Icons.Default.ShoppingCart),
    NavItem(Routes.INVESTMENTS, "Investments", Icons.Default.TrendingUp),
    NavItem(Routes.BAZAR_ITEMS, "Bazar Items", Icons.Default.MenuBook),
    NavItem(Routes.TASKS, "Tasks", Icons.Default.CheckCircle),
    NavItem(Routes.CALENDAR, "Calendar", Icons.Default.CalendarMonth),
    NavItem(Routes.PRODUCTS, "Products", Icons.Default.Inventory),
)

// Manages navigation between the entry list and the entry form within the Entry tab.
@Composable
private fun EntryTabScreen(
    onNavigateToLogin: () -> Unit,
    onOpenDrawer: () -> Unit,
    onFormActiveChange: (Boolean) -> Unit = {},
) {
    var formArgs by remember { mutableStateOf<Pair<String, EntryMode>?>(null) }
    val args = formArgs

    LaunchedEffect(args) { onFormActiveChange(args != null) }

    if (args == null) {
        EntryListScreen(
            onOpenDrawer = onOpenDrawer,
            onNavigateToForm = { date, mode -> formArgs = date to mode },
        )
    } else {
        EntryScreen(
            initialDate = args.first,
            readOnly = args.second == EntryMode.VIEW,
            onNavigateToLogin = onNavigateToLogin,
            onOpenDrawer = onOpenDrawer,
            onBack = { formArgs = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SoupressoApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("soupresso_prefs", Context.MODE_PRIVATE) }

    var themeMode by remember {
        mutableStateOf(
            runCatching { ThemeMode.valueOf(prefs.getString("theme", ThemeMode.SYSTEM.name)!!) }
                .getOrDefault(ThemeMode.SYSTEM)
        )
    }
    fun cycleTheme() {
        themeMode = when (themeMode) {
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.SYSTEM
            ThemeMode.SYSTEM -> ThemeMode.LIGHT
        }
        prefs.edit().putString("theme", themeMode.name).apply()
    }

    SoupressoTheme(themeMode = themeMode) {
        // Keep status bar icons in sync with current theme
        val isDarkTheme = when (themeMode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
        }
        val view = androidx.compose.ui.platform.LocalView.current
        if (!view.isInEditMode) {
            SideEffect {
                val window = (view.context as android.app.Activity).window
                androidx.core.view.WindowCompat.getInsetsController(window, view)
                    .isAppearanceLightStatusBars = !isDarkTheme
            }
        }

        var isLoggedIn by remember { mutableStateOf(ApiClient.hasSession()) }
        var sessionExpiredNotice by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            ApiClient.sessionExpired.collect { sessionExpiredNotice = true; isLoggedIn = false }
        }
        if (!isLoggedIn) {
            LoginScreen(
                sessionExpired = sessionExpiredNotice,
                onLoginSuccess = { sessionExpiredNotice = false; isLoggedIn = true },
            )
            return@SoupressoTheme
        }

        val pagerState = rememberPagerState(initialPage = 0) { BOTTOM_TABS.size }
        val scope = rememberCoroutineScope()
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        var overlayRoute by remember { mutableStateOf<String?>(null) }
        var entryFormActive by remember { mutableStateOf(false) }

        // Full-screen loading overlay on app start — hides nav chrome until first page is ready
        var appLoadingVisible by remember(isLoggedIn) { mutableStateOf(true) }
        LaunchedEffect(isLoggedIn) {
            delay(1400)
            appLoadingVisible = false
        }

        BackHandler(enabled = overlayRoute != null) { overlayRoute = null }

        // Reset form-active lock when user navigates away from the entry tab
        LaunchedEffect(pagerState.currentPage) {
            if (pagerState.currentPage != 1) entryFormActive = false
        }

        fun openDrawer() = scope.launch { drawerState.open() }
        fun closeDrawer() = scope.launch { drawerState.close() }

        CompositionLocalProvider(LocalAppLoadingCovered provides appLoadingVisible) {
        Box(modifier = Modifier.fillMaxSize()) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = !entryFormActive,
            drawerContent = {
                ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.background) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BrandGreen)
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = R.drawable.soupresso_icon),
                                contentDescription = "Soupresso",
                                modifier = Modifier.size(44.dp).clip(CircleShape),
                                contentScale = ContentScale.Crop,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Soupresso",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    "Cash Register",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.7f),
                                )
                            }
                            IconButton(onClick = { cycleTheme() }) {
                                Icon(
                                    imageVector = when (themeMode) {
                                        ThemeMode.LIGHT -> Icons.Default.LightMode
                                        ThemeMode.DARK -> Icons.Default.DarkMode
                                        ThemeMode.SYSTEM -> Icons.Default.Brightness6
                                    },
                                    contentDescription = "Toggle theme",
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    BOTTOM_TABS.forEachIndexed { idx, item ->
                        val isSelected = overlayRoute == null && pagerState.currentPage == idx
                        val itemColor = if (isSelected) BrandGreen else appColors.textPrimary
                        NavigationDrawerItem(
                            icon = { Icon(item.icon, null, tint = itemColor) },
                            label = { Text(item.label, color = itemColor) },
                            selected = isSelected,
                            onClick = {
                                overlayRoute = null
                                scope.launch { pagerState.animateScrollToPage(idx) }
                                closeDrawer()
                            },
                            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = BrandGreen.copy(alpha = 0.12f),
                                unselectedContainerColor = Color.Transparent,
                            ),
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = appColors.borderLight)
                    DRAWER_OVERLAY_ITEMS.forEach { item ->
                        val isSelected = overlayRoute == item.route
                        val itemColor = if (isSelected) BrandGreen else appColors.textPrimary
                        NavigationDrawerItem(
                            icon = { Icon(item.icon, null, tint = itemColor) },
                            label = { Text(item.label, color = itemColor) },
                            selected = isSelected,
                            onClick = { overlayRoute = item.route; closeDrawer() },
                            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = BrandGreen.copy(alpha = 0.12f),
                                unselectedContainerColor = Color.Transparent,
                            ),
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = appColors.borderLight)
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.Logout, null, tint = appColors.textSecondary) },
                        label = { Text("Log out", color = appColors.textSecondary) },
                        selected = false,
                        onClick = {
                            closeDrawer()
                            ApiClient.clearSession()
                            isLoggedIn = false
                        },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                        colors = NavigationDrawerItemDefaults.colors(
                            unselectedContainerColor = Color.Transparent,
                        ),
                    )
                }
            }
        ) {
            Scaffold(
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                        modifier = Modifier.border(
                            width = 0.5.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                            shape = androidx.compose.ui.graphics.RectangleShape,
                        ),
                    ) {
                        BOTTOM_TABS.forEachIndexed { idx, item ->
                            NavigationBarItem(
                                icon = { Icon(item.icon, item.label) },
                                label = { Text(item.label, style = MaterialTheme.typography.labelSmall) },
                                selected = overlayRoute == null && pagerState.currentPage == idx,
                                onClick = {
                                    overlayRoute = null
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = BrandGreen,
                                    selectedTextColor = BrandGreen,
                                    indicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(innerPadding),
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        beyondBoundsPageCount = 0,
                        userScrollEnabled = !entryFormActive,
                    ) { page ->
                        when (page) {
                            0 -> HomeScreen(
                                onNavigateToTab = { idx -> overlayRoute = null; scope.launch { pagerState.animateScrollToPage(idx) } },
                                onNavigateToOverlay = { route -> overlayRoute = route },
                                onOpenDrawer = { openDrawer() },
                            )
                            1 -> EntryTabScreen(
                                onNavigateToLogin = { ApiClient.clearSession(); isLoggedIn = false },
                                onOpenDrawer = { openDrawer() },
                                onFormActiveChange = { entryFormActive = it },
                            )
                            2 -> DashboardScreen(onOpenDrawer = { openDrawer() })
                            3 -> CashInHandScreen(onOpenDrawer = { openDrawer() })
                            4 -> SalesTallyScreen(onOpenDrawer = { openDrawer() })
                        }
                    }

                    AnimatedVisibility(
                        visible = overlayRoute != null,
                        enter = slideInHorizontally(tween(260)) { it / 6 } + fadeIn(tween(260)),
                        exit = slideOutHorizontally(tween(200)) { it / 6 } + fadeOut(tween(200)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background),
                        ) {
                            when (overlayRoute) {
                                Routes.HISTORY -> HistoryScreen(onOpenDrawer = { openDrawer() })
                                Routes.EXPENSES -> ExpensesScreen(onOpenDrawer = { openDrawer() })
                                Routes.INVESTMENTS -> InvestmentsScreen(onOpenDrawer = { openDrawer() })
                                Routes.BAZAR_ITEMS -> BazarItemsScreen(onOpenDrawer = { openDrawer() })
                                Routes.TASKS -> TasksScreen(onOpenDrawer = { openDrawer() })
                                Routes.CALENDAR -> CalendarScreen(onOpenDrawer = { openDrawer() })
                                Routes.PRODUCTS -> ProductsScreen(onOpenDrawer = { openDrawer() })
                            }
                        }
                    }
                }
            }
        }

        // Overlay sits above the full navigation chrome — covers bottom nav and top bar
        AnimatedVisibility(
            visible = appLoadingVisible,
            enter = EnterTransition.None,
            exit = fadeOut(tween(500)),
            modifier = Modifier.fillMaxSize(),
        ) {
            SoupressoLoadingScreen()
        }
        } // end Box
        } // end CompositionLocalProvider
    }
}
