package com.example

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.KhatakRepository
import com.example.data.PreferencesManager
import com.example.model.GgpkgPackage
import com.example.model.Mesh3DData
import com.example.model.PackageType
import com.example.model.ThemePreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PackageFilter {
  ALL,
  PANO,
  MODEL_3D,
  IMPORTED,
}

sealed interface ViewerTarget {
  data class PackageTarget(val pkg: GgpkgPackage, val initialMesh: Mesh3DData?) : ViewerTarget
}

data class KhatakUiState(
  val packages: List<GgpkgPackage> = emptyList(),
  val selectedFilter: PackageFilter = PackageFilter.ALL,
  val searchQuery: String = "",
  val isLoading: Boolean = true,
  val isImporting: Boolean = false,
  val statusMessage: String? = null,
  val activeViewerTarget: ViewerTarget? = null,
)

class KhatakViewModel(application: Application) : AndroidViewModel(application) {

  private val repository = KhatakRepository(application)
  private val prefs = PreferencesManager(application)

  private val _uiState = MutableStateFlow(KhatakUiState())
  val uiState: StateFlow<KhatakUiState> = _uiState.asStateFlow()

  val themePreference: StateFlow<ThemePreference> = prefs.themePreference.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = ThemePreference.LIGHT,
  )

  val autoRotateDefault: StateFlow<Boolean> = prefs.autoRotateDefault.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = true,
  )

  val showHudGrid: StateFlow<Boolean> = prefs.showHudGrid.stateIn(
    scope = viewModelScope,
    started = SharingStarted.WhileSubscribed(5_000),
    initialValue = true,
  )

  init {
    refreshLibrary()
  }

  fun refreshLibrary() {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true) }
      val pkgs = repository.loadAllPackages()
      _uiState.update {
        it.copy(
          packages = pkgs,
          isLoading = false,
        )
      }
    }
  }

  fun setFilter(filter: PackageFilter) {
    _uiState.update { it.copy(selectedFilter = filter) }
  }

  fun setSearchQuery(query: String) {
    _uiState.update { it.copy(searchQuery = query) }
  }

  fun openPackage(pkg: GgpkgPackage) {
    viewModelScope.launch {
      val mesh = repository.loadMeshForPackage(pkg)
      _uiState.update {
        it.copy(activeViewerTarget = ViewerTarget.PackageTarget(pkg, mesh))
      }
    }
  }

  fun closeViewer() {
    _uiState.update { it.copy(activeViewerTarget = null) }
  }

  fun importPackageUri(uri: Uri, autoOpen: Boolean = true) {
    viewModelScope.launch {
      _uiState.update { it.copy(isImporting = true) }
      val result = repository.importFromUri(uri)
      result.fold(
        onSuccess = { imported ->
          val pkgs = repository.loadAllPackages()
          val mesh = repository.loadMeshForPackage(imported)
          _uiState.update {
            it.copy(
              packages = pkgs,
              isImporting = false,
              statusMessage = "فضای «${imported.title}» با موفقیت افزوده شد",
              activeViewerTarget = if (autoOpen) ViewerTarget.PackageTarget(imported, mesh) else it.activeViewerTarget,
            )
          }
        },
        onFailure = { err ->
          _uiState.update {
            it.copy(
              isImporting = false,
              statusMessage = err.message ?: "خطا در باز کردن فایل انتخاب‌شده",
            )
          }
        },
      )
    }
  }

  fun deletePackage(pkg: GgpkgPackage) {
    viewModelScope.launch {
      val deleted = repository.deletePackage(pkg)
      if (deleted) {
        val pkgs = repository.loadAllPackages()
        _uiState.update {
          it.copy(
            packages = pkgs,
            statusMessage = "فضای «${pkg.title}» حذف شد",
          )
        }
      }
    }
  }

  fun resetDefaults() {
    viewModelScope.launch {
      repository.resetDefaultPackages()
      val pkgs = repository.loadAllPackages()
      _uiState.update {
        it.copy(
          packages = pkgs,
          statusMessage = "فضاهای پیش‌فرض بازنشانی شدند",
        )
      }
    }
  }

  fun clearStatusMessage() {
    _uiState.update { it.copy(statusMessage = null) }
  }

  fun setThemePreference(pref: ThemePreference) {
    viewModelScope.launch { prefs.setThemePreference(pref) }
  }

  fun setAutoRotateDefault(enabled: Boolean) {
    viewModelScope.launch { prefs.setAutoRotateDefault(enabled) }
  }

  fun setShowHudGrid(enabled: Boolean) {
    viewModelScope.launch { prefs.setShowHudGrid(enabled) }
  }

  fun filteredPackages(state: KhatakUiState): List<GgpkgPackage> {
    return state.packages.filter { pkg ->
      val matchesFilter = when (state.selectedFilter) {
        PackageFilter.ALL -> true
        PackageFilter.PANO -> pkg.type == PackageType.PANO_360 || pkg.type == PackageType.HYBRID_GGPKG
        PackageFilter.MODEL_3D -> pkg.type == PackageType.OBJECT_3D || pkg.type == PackageType.MESH_3D || pkg.type == PackageType.HYBRID_GGPKG
        PackageFilter.IMPORTED -> !pkg.isDefault
      }
      val q = state.searchQuery.trim()
      val matchesSearch = q.isEmpty() ||
        pkg.title.contains(q, ignoreCase = true) ||
        pkg.subtitle.contains(q, ignoreCase = true) ||
        pkg.author.contains(q, ignoreCase = true)
      matchesFilter && matchesSearch
    }
  }
}
