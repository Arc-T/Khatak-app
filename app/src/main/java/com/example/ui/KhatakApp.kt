package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PanoramaPhotosphere
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.PanoramaPhotosphere
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.KhatakViewModel
import com.example.R
import com.example.ViewerTarget
import com.example.model.ThemePreference
import com.example.ui.components.KhatakTopHeader
import com.example.ui.screens.EngineSettingsScreen
import com.example.ui.screens.PackagesScreen
import com.example.ui.screens.ViewerScreen
import com.example.ui.theme.KhatakViewerTheme

enum class KhatakTab {
  SPACES,
  SETTINGS,
}

@Composable
fun KhatakApp(
  viewModel: KhatakViewModel,
  incomingFileUri: Uri? = null,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val themePreference by viewModel.themePreference.collectAsStateWithLifecycle()
  val autoRotateDefault by viewModel.autoRotateDefault.collectAsStateWithLifecycle()
  val showHudGrid by viewModel.showHudGrid.collectAsStateWithLifecycle()

  var currentTab by rememberSaveable { mutableStateOf(KhatakTab.SPACES) }
  val snackbarHostState = remember { SnackbarHostState() }

  val openDocumentLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      viewModel.importPackageUri(uri, autoOpen = true)
    }
  }

  LaunchedEffect(incomingFileUri) {
    if (incomingFileUri != null) {
      viewModel.importPackageUri(incomingFileUri, autoOpen = true)
    }
  }

  LaunchedEffect(uiState.statusMessage) {
    val msg = uiState.statusMessage
    if (msg != null) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearStatusMessage()
    }
  }

  KhatakViewerTheme(themePreference = themePreference) {
    val activeTarget = uiState.activeViewerTarget as? ViewerTarget.PackageTarget

    if (activeTarget != null) {
      ViewerScreen(
        target = activeTarget,
        defaultAutoRotate = autoRotateDefault,
        defaultShowGrid = showHudGrid,
        onBack = { viewModel.closeViewer() },
      )
    } else {
      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 800.dp

        Scaffold(
          contentWindowInsets = WindowInsets.safeDrawing,
          snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
          topBar = {
            KhatakTopHeader(
              themePreference = themePreference,
              onToggleTheme = {
                val next = if (themePreference == ThemePreference.DARK) {
                  ThemePreference.LIGHT
                } else {
                  ThemePreference.DARK
                }
                viewModel.setThemePreference(next)
              },
              modifier = Modifier.statusBarsPadding(),
            )
          },
          bottomBar = {
            if (!useRail) {
              NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
              ) {
                NavigationBarItem(
                  selected = currentTab == KhatakTab.SPACES,
                  onClick = { currentTab = KhatakTab.SPACES },
                  icon = {
                    Icon(
                      imageVector = if (currentTab == KhatakTab.SPACES) Icons.Filled.PanoramaPhotosphere else Icons.Outlined.PanoramaPhotosphere,
                      contentDescription = null,
                    )
                  },
                  label = { Text(stringResource(R.string.nav_packages)) },
                  modifier = Modifier.testTag("nav_packages"),
                )
                NavigationBarItem(
                  selected = currentTab == KhatakTab.SETTINGS,
                  onClick = { currentTab = KhatakTab.SETTINGS },
                  icon = {
                    Icon(
                      imageVector = if (currentTab == KhatakTab.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                      contentDescription = null,
                    )
                  },
                  label = { Text(stringResource(R.string.nav_engine)) },
                  modifier = Modifier.testTag("nav_engine"),
                )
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
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxHeight(),
              ) {
                NavigationRailItem(
                  selected = currentTab == KhatakTab.SPACES,
                  onClick = { currentTab = KhatakTab.SPACES },
                  icon = {
                    Icon(
                      if (currentTab == KhatakTab.SPACES) Icons.Filled.PanoramaPhotosphere else Icons.Outlined.PanoramaPhotosphere,
                      contentDescription = null,
                    )
                  },
                  label = { Text(stringResource(R.string.nav_packages)) },
                )
                NavigationRailItem(
                  selected = currentTab == KhatakTab.SETTINGS,
                  onClick = { currentTab = KhatakTab.SETTINGS },
                  icon = {
                    Icon(
                      if (currentTab == KhatakTab.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                      contentDescription = null,
                    )
                  },
                  label = { Text(stringResource(R.string.nav_engine)) },
                )
              }
            }

            Box(
              modifier = Modifier.fillMaxSize(),
              contentAlignment = Alignment.TopCenter,
            ) {
              val contentModifier = Modifier.widthIn(max = 1040.dp)
              when (currentTab) {
                KhatakTab.SPACES -> {
                  PackagesScreen(
                    uiState = uiState,
                    filteredPackages = viewModel.filteredPackages(uiState),
                    onSearchChange = viewModel::setSearchQuery,
                    onFilterChange = viewModel::setFilter,
                    onImportClick = { openDocumentLauncher.launch(arrayOf("*/*")) },
                    onOpenPackage = viewModel::openPackage,
                    onDeletePackage = viewModel::deletePackage,
                    modifier = contentModifier,
                  )
                }
                KhatakTab.SETTINGS -> {
                  EngineSettingsScreen(
                    themePreference = themePreference,
                    autoRotateDefault = autoRotateDefault,
                    onThemeChange = viewModel::setThemePreference,
                    onAutoRotateChange = viewModel::setAutoRotateDefault,
                    onResetDefaults = viewModel::resetDefaults,
                    modifier = contentModifier,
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
