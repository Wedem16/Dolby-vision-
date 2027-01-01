package com.example

import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.MainViewModel
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.PhotoStudioScreen
import com.example.ui.screens.RealityCheckScreen
import com.example.ui.screens.VideoConverterScreen
import com.example.ui.theme.HdrGold
import com.example.ui.theme.HdrGoldContainer
import com.example.ui.theme.LumaHdrTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface

enum class LumaTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    VIDEO("video", "Video", Icons.Rounded.MovieCreation, Icons.Outlined.MovieCreation),
    PHOTO("photo", "Photo", Icons.Rounded.PhotoCamera, Icons.Outlined.PhotoCamera),
    SPECS("specs", "Specs", Icons.Rounded.FactCheck, Icons.Outlined.FactCheck),
    HISTORY("history", "History", Icons.Rounded.History, Icons.Outlined.History),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as LumaHdrApp
        val factory = MainViewModel.Factory(app, app.container.conversionRepository)

        setContent {
            LumaHdrTheme {
                val viewModel: MainViewModel = viewModel(factory = factory)
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val history by viewModel.history.collectAsStateWithLifecycle()
                var currentTab by rememberSaveable { mutableStateOf(LumaTab.VIDEO) }

                // Dynamically request HDR window color mode when viewing Ultra HDR photos on Android 8+ / 14+
                LaunchedEffect(currentTab) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        window.colorMode = if (currentTab == LumaTab.PHOTO) {
                            ActivityInfo.COLOR_MODE_HDR
                        } else {
                            ActivityInfo.COLOR_MODE_DEFAULT
                        }
                    }
                }

                // Back from secondary tabs returns to Video studio home tab
                BackHandler(enabled = currentTab != LumaTab.VIDEO) {
                    currentTab = LumaTab.VIDEO
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 600.dp

                    Scaffold(
                        containerColor = ObsidianBg,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        bottomBar = {
                            if (!useRail) {
                                NavigationBar(
                                    containerColor = ObsidianSurface,
                                    windowInsets = WindowInsets.navigationBars,
                                ) {
                                    LumaTab.entries.forEach { tab ->
                                        val selected = currentTab == tab
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { currentTab = tab },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tab.label,
                                                )
                                            },
                                            label = { Text(tab.label) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = HdrGold,
                                                selectedTextColor = HdrGold,
                                                indicatorColor = HdrGoldContainer,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            ),
                                            modifier = Modifier.testTag("nav_${tab.route}"),
                                        )
                                    }
                                }
                            }
                        },
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        ) {
                            if (useRail) {
                                NavigationRail(
                                    containerColor = ObsidianSurface,
                                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                                ) {
                                    LumaTab.entries.forEach { tab ->
                                        val selected = currentTab == tab
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { currentTab = tab },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tab.label,
                                                )
                                            },
                                            label = { Text(tab.label) },
                                            colors = NavigationRailItemDefaults.colors(
                                                selectedIconColor = HdrGold,
                                                selectedTextColor = HdrGold,
                                                indicatorColor = HdrGoldContainer,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            ),
                                            modifier = Modifier.testTag("rail_${tab.route}"),
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                when (currentTab) {
                                    LumaTab.VIDEO -> VideoConverterScreen(
                                        state = uiState,
                                        onVideoPicked = viewModel::onVideoSelected,
                                        onSelectFormat = viewModel::selectVideoFormat,
                                        onSelectMastering = viewModel::selectVideoMastering,
                                        onHighlightChange = viewModel::setHighlightStrength,
                                        onSaturationChange = viewModel::setSaturationBoost,
                                        onVideoGradeChange = viewModel::setVideoGrade,
                                        onVideoScrubTimeChange = viewModel::onVideoScrubTimeChange,
                                        onVideoCompareSplitChange = viewModel::setVideoCompareSplit,
                                        onKeepAudioChange = viewModel::setKeepAudioPassthrough,
                                        onAutoSaveChange = viewModel::setAutoSaveToGallery,
                                        onConvertClick = viewModel::startVideoConversion,
                                        onCancelClick = viewModel::cancelVideoConversion,
                                    )
                                    LumaTab.PHOTO -> PhotoStudioScreen(
                                        state = uiState,
                                        onPhotoPicked = viewModel::onPhotoSelected,
                                        onResetSample = viewModel::resetToSamplePhoto,
                                        onGainBoostChange = viewModel::setPhotoGainBoost,
                                        onPhotoGradeChange = viewModel::setPhotoGrade,
                                        onExport4kChange = viewModel::setPhotoExport4k,
                                        onMotionFormatChange = viewModel::setMotionTargetFormat,
                                        onToggleGainmap = viewModel::toggleGainMapOverlay,
                                        onSplitChange = viewModel::setCompareSplit,
                                        onExportUltraHdrClick = viewModel::exportUltraHdrPhoto,
                                        onExportMotion60Click = viewModel::exportMotionClip60fps,
                                        onCancelClick = viewModel::cancelPhotoJob,
                                    )
                                    LumaTab.SPECS -> RealityCheckScreen(
                                        capabilities = uiState.capabilities,
                                        onRefreshProbe = viewModel::refreshCapabilities,
                                    )
                                    LumaTab.HISTORY -> HistoryScreen(
                                        records = history,
                                        onDeleteRecord = viewModel::deleteHistoryRecord,
                                        onClearAll = viewModel::clearAllHistory,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
