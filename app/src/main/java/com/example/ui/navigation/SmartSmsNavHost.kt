package com.example.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.i18n.LocalStrings
import com.example.ui.MainViewModel
import com.example.ui.screens.ConnectionSelectionScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.OutputDetailScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.PoolDetailScreen
import com.example.ui.screens.SettingsScreen
import kotlinx.serialization.Serializable

@Serializable
object RouteConnectionSelect

@Serializable
object RouteOverview

@Serializable
object RouteHistory

@Serializable
object RouteSettings

@Serializable
data class RouteOutputDetail(val outputIndex: Int)

@Serializable
object RoutePoolDetail

@Serializable
object RouteDiagnostics

@Composable
fun SmartSmsNavHost(viewModel: MainViewModel) {
    val s = LocalStrings.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val uiMessage by viewModel.uiMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiMessage) {
        uiMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearUiMessage()
        }
    }

    val isMainTab = currentDest?.let {
        it.hasRoute<RouteOverview>() || it.hasRoute<RouteHistory>() || it.hasRoute<RouteSettings>()
    } ?: false

    val navItems = listOf(
        Triple(RouteOverview, s.navOverview, Icons.Filled.Dashboard to Icons.Outlined.Dashboard),
        Triple(RouteHistory, s.navHistory, Icons.Filled.History to Icons.Outlined.History),
        Triple(RouteSettings, s.navSettings, Icons.Filled.Settings to Icons.Outlined.Settings)
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (isMainTab && !useRail) {
                    NavigationBar {
                        navItems.forEach { (route, label, icons) ->
                            val selected = currentDest?.hasRoute(route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(route) {
                                        popUpTo<RouteOverview> { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_${route::class.simpleName}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isMainTab && useRail) {
                    NavigationRail {
                        navItems.forEach { (route, label, icons) ->
                            val selected = currentDest?.hasRoute(route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(route) {
                                        popUpTo<RouteOverview> { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = RouteConnectionSelect,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<RouteConnectionSelect> {
                        ConnectionSelectionScreen(
                            viewModel = viewModel,
                            onConnectedNavigateToDashboard = {
                                navController.navigate(RouteOverview) {
                                    popUpTo<RouteConnectionSelect> { inclusive = true }
                                }
                            },
                            onOpenSettingsDirect = {
                                navController.navigate(RouteSettings)
                            }
                        )
                    }
                    composable<RouteOverview> {
                        OverviewScreen(
                            viewModel = viewModel,
                            onOpenOutputDetail = { idx -> navController.navigate(RouteOutputDetail(idx)) },
                            onOpenPoolDetail = { navController.navigate(RoutePoolDetail) },
                            onSwitchConnectionMode = {
                                navController.navigate(RouteConnectionSelect)
                            }
                        )
                    }
                    composable<RouteHistory> {
                        HistoryScreen(
                            viewModel = viewModel,
                            onOpenDiagnostics = { navController.navigate(RouteDiagnostics) }
                        )
                    }
                    composable<RouteSettings> {
                        SettingsScreen(
                            viewModel = viewModel,
                            onOpenDiagnostics = { navController.navigate(RouteDiagnostics) },
                            onOpenPoolConfig = { navController.navigate(RoutePoolDetail) }
                        )
                    }
                    composable<RouteOutputDetail> { entry ->
                        val args = entry.toRoute<RouteOutputDetail>()
                        OutputDetailScreen(
                            outputIndex = args.outputIndex,
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable<RoutePoolDetail> {
                        PoolDetailScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable<RouteDiagnostics> {
                        DiagnosticsScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
