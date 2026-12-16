package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PanoramaPhotosphere
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.KhatakUiState
import com.example.PackageFilter
import com.example.R
import com.example.model.GgpkgPackage
import com.example.model.PackageType
import com.example.ui.components.FileBitmapImage
import com.example.ui.components.packageTypeLabelFa

@Composable
fun PackagesScreen(
  uiState: KhatakUiState,
  filteredPackages: List<GgpkgPackage>,
  onSearchChange: (String) -> Unit,
  onFilterChange: (PackageFilter) -> Unit,
  onImportClick: () -> Unit,
  onOpenPackage: (GgpkgPackage) -> Unit,
  onDeletePackage: (GgpkgPackage) -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyVerticalGrid(
    columns = GridCells.Adaptive(minSize = 310.dp),
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item(span = { GridItemSpan(maxLineSpan) }) {
      HeroImportCard(
        isImporting = uiState.isImporting,
        spaceCount = uiState.packages.size,
        onImportClick = onImportClick,
      )
    }

    item(span = { GridItemSpan(maxLineSpan) }) {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = uiState.searchQuery,
          onValueChange = onSearchChange,
          label = { Text(stringResource(R.string.gallery_title_fa)) },
          placeholder = { Text("جستجو در گالری تور های خطاک...") },
          leadingIcon = {
            Icon(Icons.Outlined.Search, contentDescription = null)
          },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("packages_search_input"),
        )

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterPill(
            label = stringResource(R.string.filter_all),
            selected = uiState.selectedFilter == PackageFilter.ALL,
            onClick = { onFilterChange(PackageFilter.ALL) },
            tag = "filter_all",
          )
          FilterPill(
            label = stringResource(R.string.filter_pano),
            selected = uiState.selectedFilter == PackageFilter.PANO,
            onClick = { onFilterChange(PackageFilter.PANO) },
            tag = "filter_pano",
          )
          FilterPill(
            label = stringResource(R.string.filter_model_3d),
            selected = uiState.selectedFilter == PackageFilter.MODEL_3D,
            onClick = { onFilterChange(PackageFilter.MODEL_3D) },
            tag = "filter_model3d",
          )
          FilterPill(
            label = stringResource(R.string.filter_imported),
            selected = uiState.selectedFilter == PackageFilter.IMPORTED,
            onClick = { onFilterChange(PackageFilter.IMPORTED) },
            tag = "filter_imported",
          )
        }
      }
    }

    if (uiState.isLoading) {
      item(span = { GridItemSpan(maxLineSpan) }) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator()
        }
      }
    } else if (filteredPackages.isEmpty()) {
      item(span = { GridItemSpan(maxLineSpan) }) {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.PanoramaPhotosphere,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.secondary,
              modifier = Modifier.size(44.dp),
            )
            Text(
              text = "فضایی در این بخش وجود ندارد",
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text = "از دکمه افزودن فضای جدید استفاده کنید.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    } else {
      items(filteredPackages, key = { it.id }) { pkg ->
        SpaceCard(
          pkg = pkg,
          onOpen = { onOpenPackage(pkg) },
          onDelete = { onDeletePackage(pkg) },
        )
      }
    }
  }
}

@Composable
private fun HeroImportCard(
  isImporting: Boolean,
  spaceCount: Int,
  onImportClick: () -> Unit,
) {
  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  val surfaceColor = MaterialTheme.colorScheme.surface
  val outline = MaterialTheme.colorScheme.outline

  Surface(
    shape = RoundedCornerShape(22.dp),
    color = surfaceColor,
    border = BorderStroke(1.dp, outline),
    tonalElevation = 2.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Box(modifier = Modifier.fillMaxWidth()) {
      Canvas(modifier = Modifier.matchParentSize()) {
        val lineColor = outline.copy(alpha = 0.45f)
        drawLine(
          color = lineColor,
          start = Offset(size.width * 0.15f, 0f),
          end = Offset(size.width * 0.42f, size.height),
          strokeWidth = 1.5f,
        )
        drawLine(
          color = secondary.copy(alpha = 0.14f),
          start = Offset(size.width * 0.22f, 0f),
          end = Offset(size.width * 0.49f, size.height),
          strokeWidth = 2.5f,
        )
        drawLine(
          color = lineColor,
          start = Offset(0f, size.height * 0.72f),
          end = Offset(size.width, size.height * 0.28f),
          strokeWidth = 1f,
        )
      }

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.gallery_title_fa),
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
              text = "$spaceCount فضای آماده برای بازدید آفلاین",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color.White,
            border = BorderStroke(1.dp, outline),
            modifier = Modifier.size(48.dp),
          ) {
            Image(
              painter = painterResource(R.drawable.khatak_logo),
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
            )
          }
        }

        Button(
          onClick = onImportClick,
          enabled = !isImporting,
          colors = ButtonDefaults.buttonColors(
            containerColor = primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("import_space_button"),
        ) {
          if (isImporting) {
            CircularProgressIndicator(
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
              modifier = Modifier.size(18.dp),
            )
          } else {
            Icon(
              imageVector = Icons.Outlined.Add,
              contentDescription = null,
              modifier = Modifier.size(20.dp),
            )
          }
          Spacer(Modifier.width(8.dp))
          Text(
            text = if (isImporting) "در حال آماده‌سازی..." else stringResource(R.string.import_space_cta),
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    }
  }
}

@Composable
private fun FilterPill(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  tag: String,
) {
  FilterChip(
    selected = selected,
    onClick = onClick,
    label = { Text(label, style = MaterialTheme.typography.labelLarge) },
    colors = FilterChipDefaults.filterChipColors(
      selectedContainerColor = MaterialTheme.colorScheme.primary,
      selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    ),
    modifier = Modifier.testTag(tag),
  )
}

@Composable
private fun SpaceCard(
  pkg: GgpkgPackage,
  onOpen: () -> Unit,
  onDelete: () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(20.dp))
      .clickable(onClick = onOpen)
      .testTag("package_card_${pkg.id}"),
  ) {
    Column {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(176.dp),
      ) {
        val firstNode = pkg.nodes.firstOrNull()
        val highResThumb = firstNode?.cubeFacePaths?.firstOrNull()
          ?: firstNode?.equirectPath
          ?: pkg.previewImagePath
        FileBitmapImage(
          filePath = highResThumb,
          contentDescription = pkg.title,
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f)),
              )
            ),
        )

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color.Black.copy(alpha = 0.72f),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Icon(
                imageVector = if (pkg.type == PackageType.OBJECT_3D || pkg.type == PackageType.MESH_3D) {
                  Icons.Outlined.ViewInAr
                } else {
                  Icons.Outlined.PanoramaPhotosphere
                },
                contentDescription = null,
                tint = Color(0xFF22D3EE),
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = packageTypeLabelFa(pkg.type),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
              )
            }
          }

          if (pkg.isDefault) {
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.secondary,
            ) {
              Text(
                text = "پیش‌فرض",
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }
        }

        Row(
          modifier = Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .padding(14.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.Bottom,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = pkg.title,
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = if (pkg.nodes.size > 1) "${pkg.nodes.size} نقطه دید" else "فضای آماده بازدید",
              style = MaterialTheme.typography.bodyMedium,
              color = Color.White.copy(alpha = 0.85f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Surface(
            shape = CircleShape,
            color = Color.White,
            modifier = Modifier.size(38.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = stringResource(R.string.open_viewer),
                tint = Color(0xFF111111),
                modifier = Modifier.size(22.dp),
              )
            }
          }
        }
      }

      if (!pkg.isDefault) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "افزوده‌شده توسط شما",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("delete_package_${pkg.id}"),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteOutline,
              contentDescription = stringResource(R.string.delete_package),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
