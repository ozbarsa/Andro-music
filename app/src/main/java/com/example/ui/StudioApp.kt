package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.*
import com.example.ui.theme.*

data class StudioDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val isPrimaryPhoneTab: Boolean
)

val STUDIO_DESTINATIONS = listOf(
    StudioDestination("home", "Home", Icons.Rounded.Home, true),
    StudioDestination("record", "Record", Icons.Rounded.FiberManualRecord, true),
    StudioDestination("studio", "Studio", Icons.Rounded.ViewTimeline, true),
    StudioDestination("ai_enhance", "AI Enhance", Icons.Rounded.AutoAwesome, true),
    StudioDestination("mixing", "Mixing", Icons.Rounded.Tune, true),
    StudioDestination("mastering", "Mastering", Icons.Rounded.GraphicEq, false),
    StudioDestination("projects", "Projects", Icons.Rounded.FolderOpen, false),
    StudioDestination("presets", "Presets", Icons.Rounded.LibraryMusic, false),
    StudioDestination("settings", "Settings", Icons.Rounded.Settings, false)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioApp(
    viewModel: StudioViewModel = viewModel()
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "home"
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val currentProject by viewModel.currentProject.collectAsStateWithLifecycle()

    fun navigateTo(route: String) {
        if (route == currentRoute) return
        navController.navigate(route) {
            popUpTo("home") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioObsidian)
    ) {
        val isWideScreen = maxWidth >= 720.dp

        Scaffold(
            containerColor = StudioObsidian,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                Column(modifier = Modifier.background(StudioCharcoal)) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = StudioCharcoal,
                            titleContentColor = TextPrimary
                        ),
                        title = {
                            Column {
                                Text(
                                    text = "ULTRA STUDIO AI",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StudioAmber,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = currentProject.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { navigateTo("mastering") },
                                modifier = Modifier.testTag("top_mastering_button")
                            ) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = "Mastering & Analysis Lab",
                                    tint = if (currentRoute == "mastering") StudioCyan else TextSecondary
                                )
                            }
                            IconButton(
                                onClick = { navigateTo("projects") },
                                modifier = Modifier.testTag("top_projects_button")
                            ) {
                                Icon(
                                    Icons.Rounded.FolderOpen,
                                    contentDescription = "Projects & Export",
                                    tint = if (currentRoute == "projects") StudioCyan else TextSecondary
                                )
                            }
                            IconButton(
                                onClick = { navigateTo("settings") },
                                modifier = Modifier.testTag("top_settings_button")
                            ) {
                                Icon(
                                    Icons.Rounded.Settings,
                                    contentDescription = "Settings",
                                    tint = if (currentRoute == "settings") StudioCyan else TextSecondary
                                )
                            }
                        }
                    )

                    // On phones, provide a clean 1-tap horizontal Room Switcher for all 9 studio rooms
                    if (!isWideScreen) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            STUDIO_DESTINATIONS.forEach { dest ->
                                val selected = currentRoute == dest.route
                                FilterChip(
                                    selected = selected,
                                    onClick = { navigateTo(dest.route) },
                                    label = { Text(dest.label) },
                                    leadingIcon = {
                                        Icon(
                                            dest.icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("room_chip_${dest.route}")
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = statusBanner != StudioStatusBanner.None) {
                        val (bg, textColor, msg, isProgress) = when (val b = statusBanner) {
                            is StudioStatusBanner.Processing -> QuadBanner(StudioCyanDim, StudioCyan, b.message, true)
                            is StudioStatusBanner.Info -> QuadBanner(StudioRackElevated, StudioEmerald, b.message, false)
                            is StudioStatusBanner.Error -> QuadBanner(StudioCrimson.copy(alpha = 0.22f), StudioCrimson, b.message, false)
                            StudioStatusBanner.None -> QuadBanner(StudioObsidian, TextPrimary, "", false)
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = bg
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (isProgress) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = textColor
                                        )
                                    }
                                    Text(msg, style = MaterialTheme.typography.bodyMedium, color = textColor)
                                }
                                if (!isProgress) {
                                    TextButton(onClick = { viewModel.dismissBanner() }) {
                                        Text("OK", color = textColor)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (!isWideScreen) {
                    NavigationBar(
                        containerColor = StudioCharcoal,
                        contentColor = TextPrimary
                    ) {
                        STUDIO_DESTINATIONS.filter { it.isPrimaryPhoneTab }.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        dest.icon,
                                        contentDescription = dest.label,
                                        tint = if (dest.route == "record") StudioCrimson
                                        else if (selected) StudioAmber
                                        else TextSecondary
                                    )
                                },
                                label = {
                                    Text(
                                        dest.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("nav_${dest.route}")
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
                if (isWideScreen) {
                    NavigationRail(
                        containerColor = StudioCharcoal,
                        contentColor = TextPrimary
                    ) {
                        STUDIO_DESTINATIONS.forEach { dest ->
                            NavigationRailItem(
                                selected = currentRoute == dest.route,
                                onClick = { navigateTo(dest.route) },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = "home",
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 820.dp)
                    ) {
                        composable("home") {
                            HomeScreen(viewModel = viewModel, onNavigate = ::navigateTo)
                        }
                        composable("record") {
                            RecordScreen(
                                viewModel = viewModel,
                                onNavigateToStudio = { navigateTo("studio") }
                            )
                        }
                        composable("studio") {
                            StudioScreen(viewModel = viewModel, onNavigate = ::navigateTo)
                        }
                        composable("ai_enhance") {
                            AiEnhanceScreen(viewModel = viewModel)
                        }
                        composable("mixing") {
                            MixingScreen(viewModel = viewModel)
                        }
                        composable("mastering") {
                            MasteringScreen(viewModel = viewModel)
                        }
                        composable("projects") {
                            ProjectsScreen(
                                viewModel = viewModel,
                                onOpenStudio = { navigateTo("studio") }
                            )
                        }
                        composable("presets") {
                            PresetsScreen(viewModel = viewModel)
                        }
                        composable("settings") {
                            SettingsScreen(viewModel = viewModel)
                        }
                    }
                }
            }
        }
    }
}

private data class QuadBanner(
    val bg: androidx.compose.ui.graphics.Color,
    val fg: androidx.compose.ui.graphics.Color,
    val message: String,
    val isProgress: Boolean
)
