package com.pocket.ledger.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pocket.ledger.LedgerApp
import com.pocket.ledger.data.AppSettings
import com.pocket.ledger.ui.screens.BooksScreen
import com.pocket.ledger.ui.screens.BudgetScreen
import com.pocket.ledger.ui.screens.CalendarScreen
import com.pocket.ledger.ui.screens.CategoryScreen
import com.pocket.ledger.ui.screens.ChangelogScreen
import com.pocket.ledger.ui.screens.EditScreen
import com.pocket.ledger.ui.screens.GuideScreen
import com.pocket.ledger.ui.screens.HomeScreen
import com.pocket.ledger.ui.screens.PendingScreen
import com.pocket.ledger.ui.screens.RecurringScreen
import com.pocket.ledger.ui.screens.ReportScreen
import com.pocket.ledger.ui.screens.SearchScreen
import com.pocket.ledger.ui.screens.SettingsScreen
import com.pocket.ledger.ui.screens.StatsScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun AppRoot(
    initialTxId: Long?,
    initialPending: Boolean = false,
    onTxConsumed: () -> Unit,
    onPendingConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as LedgerApp
    val settingsFlow = app.settings.settings
    val settings: AppSettings by settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()

    // 第一次打开：先看权限引导
    LaunchedEffect(Unit) {
        val current = settingsFlow.first()
        if (!current.guideSeen) {
            nav.navigate("guide")
        }
    }

    // 从"待确认账单"通知点进来
    LaunchedEffect(initialTxId) {
        val id = initialTxId
        if (id != null && id > 0) {
            nav.navigate("edit/$id")
            onTxConsumed()
        }
    }

    // 从流体云/实时通知点进来：直接到待确认列表
    LaunchedEffect(initialPending) {
        if (initialPending) {
            nav.navigate("pending")
            onPendingConsumed()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AppBackground(settings)
        NavHost(navController = nav, startDestination = "home", modifier = Modifier.fillMaxSize()) {
            composable("home") {
                HomeScreen(
                    onAdd = { nav.navigate("edit/-1") },
                    onOpenTx = { id -> nav.navigate("edit/$id") },
                    onOpenPending = { nav.navigate("pending") },
                    onOpenSettings = { nav.navigate("settings") },
                    onOpenCategories = { nav.navigate("categories") },
                    onOpenSearch = { nav.navigate("search") },
                    onOpenCalendar = { nav.navigate("calendar") },
                    onOpenStats = { nav.navigate("stats") },
                )
            }
            composable("stats") {
                StatsScreen(
                    onBack = { nav.popBackStack() },
                    onOpenReport = { nav.navigate("report") },
                )
            }
            composable(
                route = "edit/{txId}",
                arguments = listOf(navArgument("txId") { type = NavType.LongType }),
            ) { entry ->
                val txId = entry.arguments?.getLong("txId") ?: -1L
                EditScreen(txId = txId, onBack = { nav.popBackStack() })
            }
            composable("pending") {
                PendingScreen(
                    onBack = { nav.popBackStack() },
                    onOpenTx = { id -> nav.navigate("edit/$id") },
                )
            }
            composable("categories") {
                CategoryScreen(onBack = { nav.popBackStack() })
            }
            composable("settings") {
                SettingsScreen(
                    onBack = { nav.popBackStack() },
                    onOpenGuide = { nav.navigate("guide") },
                    onOpenBudget = { nav.navigate("budget") },
                    onOpenRecurring = { nav.navigate("recurring") },
                    onOpenChangelog = { nav.navigate("changelog") },
                    onOpenBooks = { nav.navigate("books") },
                )
            }
            composable("changelog") {
                ChangelogScreen(onBack = { nav.popBackStack() })
            }
            composable("books") {
                BooksScreen(onBack = { nav.popBackStack() })
            }
            composable("report") {
                ReportScreen(onBack = { nav.popBackStack() })
            }
            composable("calendar") {
                CalendarScreen(
                    onBack = { nav.popBackStack() },
                    onOpenTx = { id -> nav.navigate("edit/$id") },
                )
            }
            composable("search") {
                SearchScreen(
                    onBack = { nav.popBackStack() },
                    onOpenTx = { id -> nav.navigate("edit/$id") },
                )
            }
            composable("budget") {
                BudgetScreen(onBack = { nav.popBackStack() })
            }
            composable("recurring") {
                RecurringScreen(onBack = { nav.popBackStack() })
            }
            composable("guide") {
                val finish = {
                    scope.launch {
                        app.settings.setGuideSeen(true)
                        nav.popBackStack()
                    }
                    Unit
                }
                GuideScreen(onBack = { finish() }, onDone = { finish() })
            }
        }
    }
}
