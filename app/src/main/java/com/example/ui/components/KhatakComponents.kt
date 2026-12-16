package com.example.ui.components

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PackageType
import com.example.model.ThemePreference
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun KhatakTopHeader(
  themePreference: ThemePreference,
  onToggleTheme: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val websiteDomain = stringResource(R.string.website_domain)
  val websiteUrl = stringResource(R.string.website_url)
  val isDark = MaterialTheme.colorScheme.background.red < 0.2f

  Surface(
    modifier = modifier.fillMaxWidth(),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
  ) {
    Column {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.weight(1f),
        ) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.size(46.dp),
          ) {
            Image(
              painter = painterResource(id = R.drawable.khatak_logo),
              contentDescription = stringResource(R.string.logo_cd),
              contentScale = ContentScale.Crop,
              modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
            )
          }

          Column {
            Text(
              text = stringResource(R.string.brand_title_fa),
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable {
                  runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(websiteUrl)))
                  }
                }
                .padding(vertical = 2.dp)
                .testTag("header_website_link"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Language,
                contentDescription = websiteDomain,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = websiteDomain,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
          }
        }

        IconButton(
          onClick = onToggleTheme,
          modifier = Modifier.testTag("theme_toggle_button"),
        ) {
          Icon(
            imageVector = if (isDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
            contentDescription = "تغییر پوسته",
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
    }
  }
}

@Composable
fun FileBitmapImage(
  filePath: String?,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  contentScale: ContentScale = ContentScale.Crop,
) {
  val bitmap by produceState<Bitmap?>(initialValue = null, key1 = filePath) {
    value = withContext(Dispatchers.IO) {
      if (filePath.isNullOrBlank()) return@withContext null
      val f = File(filePath)
      if (!f.exists()) return@withContext null
      val opts = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.ARGB_8888
        inScaled = false
      }
      BitmapFactory.decodeFile(filePath, opts)
    }
  }

  if (bitmap != null) {
    Image(
      bitmap = bitmap!!.asImageBitmap(),
      contentDescription = contentDescription,
      contentScale = contentScale,
      modifier = modifier,
    )
  } else {
    Box(
      modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Rounded.ViewInAr,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.size(36.dp),
      )
    }
  }
}

fun packageTypeLabelFa(type: PackageType): String = when (type) {
  PackageType.PANO_360 -> "تور ۳۶۰°"
  PackageType.OBJECT_3D -> "نمای سه‌بعدی"
  PackageType.HYBRID_GGPKG -> "فضای تعاملی"
  PackageType.MESH_3D -> "مدل سه‌بعدی"
}
