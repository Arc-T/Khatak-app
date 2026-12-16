package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PanoramaPhotosphere
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ViewerTarget
import com.example.model.HotspotItem
import com.example.model.RenderMode
import com.example.viewer.CameraSnapshot
import com.example.viewer.KhatakGLRenderer
import com.example.viewer.KhatakGLSurfaceView
import kotlin.math.roundToInt

@Composable
fun ViewerScreen(
  target: ViewerTarget.PackageTarget,
  defaultAutoRotate: Boolean,
  defaultShowGrid: Boolean,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  val pkg = target.pkg
  val mesh = target.initialMesh
  val title = pkg.title

  val nodes = pkg.nodes
  var activeNodeIndex by remember(target) { mutableIntStateOf(0) }
  val activeNode = nodes.getOrNull(activeNodeIndex)

  val hasPano = activeNode?.equirectPath != null || (activeNode?.cubeFacePaths?.size == 6)
  val hasMesh = mesh != null && mesh.vertexCount > 0

  var renderMode by remember(target) {
    mutableStateOf(
      when {
        pkg.modelFilePath != null && !hasPano -> RenderMode.SHADED
        hasPano -> RenderMode.PANORAMA_360
        else -> RenderMode.SHADED
      }
    )
  }

  var autoRotate by remember(target) { mutableStateOf(defaultAutoRotate) }
  var gyroEnabled by remember(target) { mutableStateOf(false) }
  var showGrid by remember(target) { mutableStateOf(defaultShowGrid) }
  var resetSignal by remember { mutableIntStateOf(0) }
  var cameraSnapshot by remember { mutableStateOf<CameraSnapshot?>(null) }
  var selectedHotspot by remember(activeNodeIndex, target) { mutableStateOf<HotspotItem?>(null) }

  val isDarkBg = MaterialTheme.colorScheme.background.red < 0.2f

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(if (isDarkBg) Color(0xFF0D1014) else Color(0xFFF6F5F1)),
  ) {
    KhatakGLSurfaceView(
      modifier = Modifier.fillMaxSize(),
      renderMode = renderMode,
      mesh = mesh,
      panoramaImagePath = activeNode?.equirectPath,
      cubeFacePaths = activeNode?.cubeFacePaths.orEmpty(),
      initialPan = activeNode?.initialPan ?: 0f,
      initialTilt = activeNode?.initialTilt ?: 0f,
      initialFov = activeNode?.initialFov ?: 75f,
      autoRotate = autoRotate,
      gyroEnabled = gyroEnabled,
      showGrid = showGrid,
      isDarkBackground = isDarkBg,
      resetSignal = resetSignal,
      onCameraUpdated = { snap -> cameraSnapshot = snap },
    )

    if (renderMode == RenderMode.PANORAMA_360 && activeNode != null && cameraSnapshot != null) {
      val snap = cameraSnapshot!!
      val density = LocalDensity.current
      val halfW = with(density) { 24.dp.toPx() }
      activeNode.hotspots.forEach { hs ->
        val projected = KhatakGLRenderer.projectHotspot(hs.pan, hs.tilt, snap)
        if (projected != null) {
          val (px, py) = projected
          Box(
            modifier = Modifier
              .offset { IntOffset((px - halfW).roundToInt(), (py - halfW).roundToInt()) },
          ) {
            Surface(
              shape = CircleShape,
              color = if (hs.isNodeLink) Color(0xFF0E7490).copy(alpha = 0.92f) else Color(0xFF111111).copy(alpha = 0.88f),
              border = BorderStroke(1.5.dp, Color.White),
              modifier = Modifier
                .size(48.dp)
                .clickable {
                  if (hs.isNodeLink && hs.targetNodeId != null) {
                    val targetIdx = nodes.indexOfFirst { it.id == hs.targetNodeId }
                    if (targetIdx >= 0) {
                      activeNodeIndex = targetIdx
                      selectedHotspot = null
                    }
                  } else {
                    selectedHotspot = hs
                  }
                }
                .testTag("hotspot_${hs.id}"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = if (hs.isNodeLink) Icons.Rounded.LocationOn else Icons.Outlined.Info,
                  contentDescription = hs.title,
                  tint = Color.White,
                  modifier = Modifier.size(22.dp),
                )
              }
            }
          }
        }
      }
    }

    // Minimal Top Bar
    Column(
      modifier = Modifier
        .align(Alignment.TopCenter)
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("viewer_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.back_cd),
            )
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = title,
              style = MaterialTheme.typography.titleMedium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            val sub = when {
              renderMode == RenderMode.PANORAMA_360 -> activeNode?.title ?: "نمای ۳۶۰ درجه"
              else -> "نمای سه‌بعدی"
            }
            Text(
              text = sub,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      if (nodes.size > 1) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          nodes.forEachIndexed { index, node ->
            val selected = index == activeNodeIndex && renderMode == RenderMode.PANORAMA_360
            FilterChip(
              selected = selected,
              onClick = {
                activeNodeIndex = index
                renderMode = RenderMode.PANORAMA_360
                selectedHotspot = null
              },
              label = { Text(node.title, style = MaterialTheme.typography.labelLarge) },
              colors = FilterChipDefaults.filterChipColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                selectedContainerColor = MaterialTheme.colorScheme.secondary,
                selectedLabelColor = Color.White,
              ),
              modifier = Modifier.testTag("tour_node_$index"),
            )
          }
        }
      }
    }

    AnimatedVisibility(
      visible = selectedHotspot != null,
      enter = fadeIn(),
      exit = fadeOut(),
      modifier = Modifier
        .align(Alignment.Center)
        .padding(horizontal = 24.dp),
    ) {
      selectedHotspot?.let { hs ->
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = hs.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.secondary,
              )
              IconButton(onClick = { selectedHotspot = null }) {
                Icon(Icons.Rounded.Close, contentDescription = "بستن")
              }
            }
            if (hs.description.isNotBlank()) {
              Text(
                text = hs.description,
                style = MaterialTheme.typography.bodyMedium,
              )
            }
          }
        }
      }
    }

    // Minimal Bottom Controls
    Column(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 12.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (hasMesh && hasPano) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
          RenderModeChip(
            label = stringResource(R.string.render_mode_pano),
            selected = renderMode == RenderMode.PANORAMA_360,
            icon = Icons.Outlined.PanoramaPhotosphere,
            onClick = { renderMode = RenderMode.PANORAMA_360 },
            tag = "mode_pano",
          )
          RenderModeChip(
            label = stringResource(R.string.render_mode_shaded),
            selected = renderMode == RenderMode.SHADED,
            icon = Icons.Outlined.ViewInAr,
            onClick = { renderMode = RenderMode.SHADED },
            tag = "mode_shaded",
          )
          RenderModeChip(
            label = stringResource(R.string.render_mode_wireframe),
            selected = renderMode == RenderMode.WIREFRAME,
            icon = Icons.Outlined.GridOn,
            onClick = { renderMode = RenderMode.WIREFRAME },
            tag = "mode_wireframe",
          )
          RenderModeChip(
            label = stringResource(R.string.render_mode_xray),
            selected = renderMode == RenderMode.XRAY,
            icon = Icons.Outlined.Layers,
            onClick = { renderMode = RenderMode.XRAY },
            tag = "mode_xray",
          )
        }
      } else if (hasMesh) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
          RenderModeChip(
            label = stringResource(R.string.render_mode_shaded),
            selected = renderMode == RenderMode.SHADED,
            icon = Icons.Outlined.ViewInAr,
            onClick = { renderMode = RenderMode.SHADED },
            tag = "mode_shaded",
          )
          RenderModeChip(
            label = stringResource(R.string.render_mode_wireframe),
            selected = renderMode == RenderMode.WIREFRAME,
            icon = Icons.Outlined.GridOn,
            onClick = { renderMode = RenderMode.WIREFRAME },
            tag = "mode_wireframe",
          )
          RenderModeChip(
            label = stringResource(R.string.render_mode_xray),
            selected = renderMode == RenderMode.XRAY,
            icon = Icons.Outlined.Layers,
            onClick = { renderMode = RenderMode.XRAY },
            tag = "mode_xray",
          )
        }
      }

      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ViewerActionToggle(
            icon = Icons.Outlined.Explore,
            label = stringResource(R.string.toggle_gyro),
            active = gyroEnabled,
            onClick = { gyroEnabled = !gyroEnabled },
            tag = "toggle_gyro",
          )
          ViewerActionToggle(
            icon = Icons.Outlined.AutoMode,
            label = stringResource(R.string.toggle_autorotate),
            active = autoRotate,
            onClick = { autoRotate = !autoRotate },
            tag = "toggle_autorotate",
          )
          ViewerActionToggle(
            icon = Icons.Outlined.CenterFocusWeak,
            label = stringResource(R.string.reset_camera),
            active = false,
            onClick = { resetSignal++ },
            tag = "reset_camera",
          )
        }
      }
    }
  }
}

@Composable
private fun RenderModeChip(
  label: String,
  selected: Boolean,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  onClick: () -> Unit,
  tag: String,
) {
  FilterChip(
    selected = selected,
    onClick = onClick,
    leadingIcon = {
      Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
    },
    label = { Text(label, style = MaterialTheme.typography.labelLarge) },
    colors = FilterChipDefaults.filterChipColors(
      containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
      selectedContainerColor = MaterialTheme.colorScheme.primary,
      selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
      selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
    ),
    modifier = Modifier.testTag(tag),
  )
}

@Composable
private fun ViewerActionToggle(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  active: Boolean,
  onClick: () -> Unit,
  tag: String,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
    modifier = Modifier
      .clickable(onClick = onClick)
      .testTag(tag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}
