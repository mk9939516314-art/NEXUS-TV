package com.nexustv.player.ui

import android.content.pm.ActivityInfo
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nexustv.player.domain.model.AppSettings
import com.nexustv.player.ui.navigation.Routes
import com.nexustv.player.ui.screens.BrowseScreen
import com.nexustv.player.ui.screens.GuideScreen
import com.nexustv.player.ui.screens.HomeScreen
import com.nexustv.player.ui.screens.LibraryScreen
import com.nexustv.player.ui.screens.PlayerScreen
import com.nexustv.player.ui.screens.SearchScreen
import com.nexustv.player.ui.screens.SettingsScreen
import com.nexustv.player.ui.screens.SplashScreen
import com.nexustv.player.ui.theme.NexusTheme

private data class Tab(val route: String, val prefix: String, val label: String, val icon: ImageVector, val iconOff: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
    Tab(Routes.BROWSE_BASE, "browse", "Channels", Icons.Filled.GridView, Icons.Outlined.GridView),
    Tab(Routes.GUIDE, "guide", "Guide", Icons.Filled.Schedule, Icons.Outlined.Schedule),
    Tab(Routes.LIBRARY, "library", "Library", Icons.Filled.Favorite, Icons.Outlined.FavoriteBorder)
)

@Composable
fun NexusRoot() {
    val container = LocalContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    NexusTheme(settings.theme) {
        val nav = androidx.navigation.compose.rememberNavController()
        val entry by nav.currentBackStackEntryAsState()
        val route = entry?.destination?.route
        val activity = LocalContext.current.findActivity()

        // Browsing is portrait; the player manages its own orientation.
        LaunchedEffect(route) {
            if (route != null && !route.startsWith("player")) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }

        val showBottom = route?.let { r -> tabs.any { r.startsWith(it.prefix) } } == true

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showBottom) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)) {
                        tabs.forEach { t ->
                            val selected = route?.startsWith(t.prefix) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) nav.navigate(t.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(if (selected) t.icon else t.iconOff, t.label) },
                                label = { Text(t.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                )
                            )
                        }
                    }
                }
            }
        ) { padding ->
            NavHost(
                navController = nav,
                startDestination = Routes.SPLASH,
                modifier = Modifier.padding(bottom = padding.calculateBottomPadding())
            ) {
                composable(Routes.SPLASH) { SplashScreen(nav) }
                composable(Routes.HOME) { HomeScreen(nav) }
                composable(
                    Routes.BROWSE,
                    arguments = listOf(
                        navArgument("country") { type = NavType.StringType; nullable = true; defaultValue = null },
                        navArgument("category") { type = NavType.StringType; nullable = true; defaultValue = null }
                    )
                ) { e -> BrowseScreen(nav, e.arguments?.getString("country"), e.arguments?.getString("category")) }
                composable(Routes.SEARCH) { SearchScreen(nav) }
                composable(Routes.GUIDE) { GuideScreen(nav) }
                composable(Routes.LIBRARY) { LibraryScreen(nav) }
                composable(Routes.SETTINGS) { SettingsScreen(nav) }
                composable(Routes.PLAYER, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    PlayerScreen(e.arguments?.getString("id").orEmpty(), nav)
                }
            }
        }
    }
}
