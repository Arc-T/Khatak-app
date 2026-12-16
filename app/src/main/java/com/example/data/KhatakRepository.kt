package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.GgpkgPackage
import com.example.model.Mesh3DData
import com.example.model.PackageType
import com.example.model.PanoNode
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class KhatakRepository(private val context: Context) {

  private val packagesRoot = File(context.filesDir, "khatak_packages")
  private val seedSignatureFile = File(packagesRoot, ".seed_signature")

  suspend fun ensureDefaultPackagesSeeded() = withContext(Dispatchers.IO) {
    packagesRoot.mkdirs()

    val defaultFiles = context.assets.list("default_packages").orEmpty()
      .filter { it.endsWith(".ggpkg", ignoreCase = true) }
      .sorted()

    // Compute signature from asset filenames + byte sizes so replacing default_packages always re-seeds cleanly
    val signature = buildString {
      append("v2:")
      for (assetName in defaultFiles) {
        val size = runCatching {
          context.assets.openFd("default_packages/$assetName").use { it.length }
        }.getOrElse {
          context.assets.open("default_packages/$assetName").use { it.available().toLong() }
        }
        append(assetName).append(':').append(size).append(';')
      }
    }

    val existingSig = if (seedSignatureFile.exists()) seedSignatureFile.readText() else ""
    if (existingSig == signature && defaultFiles.all { File(packagesRoot, "default_" + it.removeSuffix(".ggpkg")).exists() }) {
      return@withContext
    }

    // Remove all old default_* directories when bundled defaults change
    packagesRoot.listFiles()
      ?.filter { it.isDirectory && it.name.startsWith("default_") }
      ?.forEach { it.deleteRecursively() }

    for (assetName in defaultFiles) {
      val baseName = assetName.removeSuffix(".ggpkg")
      val id = "default_$baseName"
      val pkgDir = File(packagesRoot, id)
      val (count, bytes) = context.assets.open("default_packages/$assetName").use { stream ->
        GgpkgParser.extractArchive(stream, pkgDir)
      }
      val parsed = GgpkgParser.parseExtractedPackage(
        packageId = id,
        rootDir = pkgDir,
        fallbackTitle = baseName,
        isDefault = true,
        fileCount = count,
        totalBytes = bytes,
      )
      File(pkgDir, ".khatak_meta.json").writeText(GgpkgParser.toMetadataJson(parsed))
    }
    seedSignatureFile.writeText(signature)
  }

  suspend fun loadAllPackages(): List<GgpkgPackage> = withContext(Dispatchers.IO) {
    ensureDefaultPackagesSeeded()
    val dirs = packagesRoot.listFiles()?.filter { it.isDirectory } ?: emptyList()
    dirs.mapNotNull { dir ->
      val metaFile = File(dir, ".khatak_meta.json")
      val meta = if (metaFile.exists()) {
        runCatching { JSONObject(metaFile.readText()) }.getOrNull()
      } else null
      val isDefault = meta?.optBoolean("isDefault", dir.name.startsWith("default_")) ?: dir.name.startsWith("default_")
      val fallbackTitle = meta?.optString("title")?.takeIf { it.isNotBlank() } ?: dir.name.removePrefix("default_")
      val count = meta?.optInt("archiveFileCount", 0) ?: 0
      val size = meta?.optLong("totalSizeBytes", 0L) ?: 0L
      runCatching {
        GgpkgParser.parseExtractedPackage(
          packageId = dir.name,
          rootDir = dir,
          fallbackTitle = fallbackTitle,
          isDefault = isDefault,
          fileCount = count,
          totalBytes = size,
        )
      }.getOrNull()
    }.sortedWith(compareByDescending<GgpkgPackage> { it.isDefault }.thenBy { it.title })
  }

  suspend fun loadMeshForPackage(pkg: GgpkgPackage): Mesh3DData? = withContext(Dispatchers.IO) {
    val path = pkg.modelFilePath ?: return@withContext null
    val file = File(path)
    if (!file.exists()) return@withContext null
    runCatching {
      FileInputStream(file).use { fis ->
        if (pkg.modelFormat == "glb") MeshParser.parseGlb(fis, file.name)
        else MeshParser.parseObj(fis, file.name)
      }
    }.getOrNull()
  }

  suspend fun importFromUri(uri: Uri): Result<GgpkgPackage> = withContext(Dispatchers.IO) {
    runCatching {
      packagesRoot.mkdirs()
      val displayName = queryDisplayName(uri) ?: "imported_package"
      val lower = displayName.lowercase()
      val id = "user_" + UUID.randomUUID().toString().take(8)
      val pkgDir = File(packagesRoot, id)
      pkgDir.mkdirs()

      val pkg = when {
        lower.endsWith(".ggpkg") || lower.endsWith(".zip") -> {
          val (count, bytes) = context.contentResolver.openInputStream(uri)?.use { stream ->
            GgpkgParser.extractArchive(stream, pkgDir)
          } ?: error("دسترسی به فایل ممکن نشد")
          GgpkgParser.parseExtractedPackage(
            packageId = id,
            rootDir = pkgDir,
            fallbackTitle = displayName.substringBeforeLast('.'),
            isDefault = false,
            fileCount = count,
            totalBytes = bytes,
          )
        }
        lower.endsWith(".obj") || lower.endsWith(".glb") -> {
          val ext = lower.substringAfterLast('.')
          val outFile = File(pkgDir, displayName)
          var bytes = 0L
          context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(outFile).use { output ->
              bytes = input.copyTo(output)
            }
          } ?: error("دسترسی به مدل ممکن نشد")
          GgpkgPackage(
            id = id,
            title = displayName.substringBeforeLast('.'),
            subtitle = "مدل سه‌بعدی واردشده (${ext.uppercase()})",
            author = "واردشده از دستگاه",
            version = "1.0",
            type = PackageType.MESH_3D,
            createdDate = "آفلاین",
            isDefault = false,
            rootDirPath = pkgDir.absolutePath,
            previewImagePath = null,
            hasHtmlEntry = false,
            htmlEntryRelativePath = null,
            nodes = emptyList(),
            modelFilePath = outFile.absolutePath,
            modelFormat = ext,
            archiveFileCount = 1,
            totalSizeBytes = bytes,
            fileTreePreview = listOf(displayName),
          )
        }
        lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") -> {
          val outFile = File(pkgDir, displayName)
          var bytes = 0L
          context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(outFile).use { output ->
              bytes = input.copyTo(output)
            }
          } ?: error("دسترسی به تصویر ممکن نشد")
          GgpkgPackage(
            id = id,
            title = displayName.substringBeforeLast('.'),
            subtitle = "تصویر محیطی ۳۶۰ درجه",
            author = "واردشده از دستگاه",
            version = "1.0",
            type = PackageType.PANO_360,
            createdDate = "آفلاین",
            isDefault = false,
            rootDirPath = pkgDir.absolutePath,
            previewImagePath = outFile.absolutePath,
            hasHtmlEntry = false,
            htmlEntryRelativePath = null,
            nodes = listOf(
              PanoNode(
                id = "node1",
                title = displayName.substringBeforeLast('.'),
                description = "نمای پانوراما واردشده به‌صورت آفلاین",
                equirectPath = outFile.absolutePath,
              )
            ),
            modelFilePath = null,
            modelFormat = null,
            archiveFileCount = 1,
            totalSizeBytes = bytes,
            fileTreePreview = listOf(displayName),
          )
        }
        else -> {
          val (count, bytes) = context.contentResolver.openInputStream(uri)?.use { stream ->
            GgpkgParser.extractArchive(stream, pkgDir)
          } ?: error("فرمت فایل پشتیبانی نمی‌شود")
          if (count == 0) {
            pkgDir.deleteRecursively()
            error("این فایل قابل نمایش نیست")
          }
          GgpkgParser.parseExtractedPackage(
            packageId = id,
            rootDir = pkgDir,
            fallbackTitle = displayName.substringBeforeLast('.'),
            isDefault = false,
            fileCount = count,
            totalBytes = bytes,
          )
        }
      }

      File(pkgDir, ".khatak_meta.json").writeText(GgpkgParser.toMetadataJson(pkg))
      pkg
    }
  }

  suspend fun deletePackage(pkg: GgpkgPackage): Boolean = withContext(Dispatchers.IO) {
    if (pkg.isDefault) return@withContext false
    File(pkg.rootDirPath).deleteRecursively()
  }

  suspend fun resetDefaultPackages() = withContext(Dispatchers.IO) {
    seedSignatureFile.delete()
    ensureDefaultPackagesSeeded()
  }

  private fun queryDisplayName(uri: Uri): String? {
    if (uri.scheme == "file") return uri.lastPathSegment
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
      ?.use { cursor ->
        if (cursor.moveToFirst()) {
          val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0) return cursor.getString(idx)
        }
      }
    return uri.lastPathSegment
  }
}
