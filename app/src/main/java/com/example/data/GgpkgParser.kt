package com.example.data

import android.util.Xml
import com.example.model.GgpkgPackage
import com.example.model.HotspotItem
import com.example.model.PackageType
import com.example.model.PanoNode
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser

object GgpkgParser {

  fun extractArchive(inputStream: InputStream, targetDir: File): Pair<Int, Long> {
    if (targetDir.exists()) targetDir.deleteRecursively()
    targetDir.mkdirs()

    val canonicalRoot = targetDir.canonicalPath
    var fileCount = 0
    var totalBytes = 0L

    ZipInputStream(inputStream.buffered()).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        if (!entry.isDirectory) {
          val outFile = File(targetDir, entry.name)
          val canonicalOut = outFile.canonicalPath
          if (!canonicalOut.startsWith(canonicalRoot + File.separator)) {
            throw SecurityException("Zip entry outside target directory: ${entry.name}")
          }
          outFile.parentFile?.mkdirs()
          FileOutputStream(outFile).use { fos ->
            val buffer = ByteArray(8192)
            var read: Int
            while (zis.read(buffer).also { read = it } != -1) {
              fos.write(buffer, 0, read)
              totalBytes += read
            }
          }
          fileCount++
        }
        zis.closeEntry()
        entry = zis.nextEntry
      }
    }
    return fileCount to totalBytes
  }

  fun parseExtractedPackage(
    packageId: String,
    rootDir: File,
    fallbackTitle: String,
    isDefault: Boolean,
    fileCount: Int,
    totalBytes: Long,
  ): GgpkgPackage {
    val allFiles = rootDir.walkTopDown().filter { it.isFile }.toList()
    val relativePaths = allFiles.map { it.relativeTo(rootDir).path.replace('\\', '/') }.sorted()

    val gginfoFile = File(rootDir, "gginfo.json").takeIf { it.exists() }
      ?: allFiles.firstOrNull { it.name.equals("gginfo.json", ignoreCase = true) }
    val gginfo = gginfoFile?.let { runCatching { JSONObject(it.readText()) }.getOrNull() }

    val panoXmlFile = File(rootDir, "pano.xml").takeIf { it.exists() }
      ?: allFiles.firstOrNull { it.name.equals("pano.xml", ignoreCase = true) }
    val objectXmlFile = File(rootDir, "object.xml").takeIf { it.exists() }
      ?: allFiles.firstOrNull { it.name.equals("object.xml", ignoreCase = true) }

    val htmlEntry = relativePaths.firstOrNull { it.equals("index.html", ignoreCase = true) }
      ?: relativePaths.firstOrNull { it.endsWith("/index.html", ignoreCase = true) }

    // Handle both Pano2VR 8 {"preview":{"img":"preview.jpg"}} and string "preview":"preview.jpg"
    val previewFromObj = gginfo?.optJSONObject("preview")?.optString("img")?.takeIf { it.isNotBlank() }
    val previewFromStr = gginfo?.optString("preview")?.takeIf { it.isNotBlank() && !it.trimStart().startsWith("{") }
    val previewRel = previewFromObj
      ?: previewFromStr
      ?: relativePaths.firstOrNull {
        it.contains("preview", ignoreCase = true) &&
          (it.endsWith(".jpg", true) || it.endsWith(".jpeg", true) || it.endsWith(".png", true))
      }
      ?: relativePaths.firstOrNull {
        it.endsWith(".jpg", true) || it.endsWith(".jpeg", true) || it.endsWith(".png", true)
      }

    val modelRel = gginfo?.optString("defaultModel")?.takeIf { it.isNotBlank() }
      ?: relativePaths.firstOrNull { it.endsWith(".glb", true) }
      ?: relativePaths.firstOrNull { it.endsWith(".obj", true) }
      ?: objectXmlFile?.let { parseObjectXmlModel(it) }

    val parsedNodes = panoXmlFile?.let { parsePanoXml(it, rootDir) }.orEmpty()

    val nodes = if (parsedNodes.isNotEmpty()) {
      parsedNodes
    } else {
      val fallbackImg = relativePaths.firstOrNull {
        !it.contains("preview", true) &&
          (it.endsWith(".jpg", true) || it.endsWith(".jpeg", true) || it.endsWith(".png", true))
      } ?: previewRel
      if (fallbackImg != null) {
        listOf(
          PanoNode(
            id = "node1",
            title = gginfo?.optString("title")?.takeIf { it.isNotBlank() } ?: fallbackTitle,
            description = gginfo?.optString("subtitle") ?: "نمای محیط ۳۶۰ درجه",
            equirectPath = File(rootDir, fallbackImg).absolutePath,
          )
        )
      } else {
        emptyList()
      }
    }

    val modelFile = modelRel?.let { File(rootDir, it) }?.takeIf { it.exists() }
    val modelFmt = modelFile?.extension?.lowercase()

    val pkgType = when {
      modelFile != null && nodes.isNotEmpty() -> PackageType.HYBRID_GGPKG
      modelFile != null -> PackageType.OBJECT_3D
      gginfo?.optString("type") == "object3d" -> PackageType.OBJECT_3D
      else -> PackageType.PANO_360
    }

    val title = gginfo?.optString("title")?.takeIf { it.isNotBlank() }
      ?: fallbackTitle
    val subtitle = gginfo?.optString("subtitle")?.takeIf { it.isNotBlank() }
      ?: if (nodes.size > 1) "تور ۳۶۰ درجه (${nodes.size} نقطه)" else "فضای ۳۶۰ درجه آفلاین"
    val author = gginfo?.optString("author")?.takeIf { it.isNotBlank() } ?: "Pano2VR"
    val playerVersion = gginfo?.optJSONObject("player")?.optString("version")?.takeIf { it.isNotBlank() }
    val version = playerVersion ?: gginfo?.optString("version")?.takeIf { it.isNotBlank() } ?: "1.0"
    val createdDate = gginfo?.optString("creationdate")?.take(10)?.takeIf { it.isNotBlank() }
      ?: gginfo?.optString("created")?.takeIf { it.isNotBlank() }
      ?: "آفلاین"

    return GgpkgPackage(
      id = packageId,
      title = title,
      subtitle = subtitle,
      author = author,
      version = version,
      type = pkgType,
      createdDate = createdDate,
      isDefault = isDefault,
      rootDirPath = rootDir.absolutePath,
      previewImagePath = previewRel?.let { File(rootDir, it).absolutePath }?.takeIf { File(it).exists() },
      hasHtmlEntry = htmlEntry != null,
      htmlEntryRelativePath = htmlEntry,
      nodes = nodes,
      modelFilePath = modelFile?.absolutePath,
      modelFormat = modelFmt,
      archiveFileCount = if (fileCount > 0) fileCount else relativePaths.size,
      totalSizeBytes = if (totalBytes > 0) totalBytes else allFiles.sumOf { it.length() },
      fileTreePreview = relativePaths.take(30),
    )
  }

  private fun parseObjectXmlModel(file: File): String? {
    return runCatching {
      val parser = Xml.newPullParser()
      FileInputStream(file).use { fis ->
        parser.setInput(fis, null)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
          if (event == XmlPullParser.START_TAG && parser.name == "input") {
            val model = parser.getAttributeValue(null, "model")
            if (!model.isNullOrBlank()) return model
          }
          event = parser.next()
        }
      }
      null
    }.getOrNull()
  }

  private fun parsePanoXml(file: File, rootDir: File): List<PanoNode> {
    val nodes = mutableListOf<PanoNode>()
    var startNodeId: String? = null
    runCatching {
      val parser = Xml.newPullParser()
      FileInputStream(file).use { fis ->
        parser.setInput(fis, null)
        var event = parser.eventType

        var curId: String? = null
        var curTitle = ""
        var curDesc = ""
        var curPan = 0f
        var curTilt = 0f
        var curFov = 75f
        var curEquirect: String? = null
        val curCubeFaces = mutableListOf<String>()
        var curHotspots = mutableListOf<HotspotItem>()
        var insideMasternode = false

        while (event != XmlPullParser.END_DOCUMENT) {
          when (event) {
            XmlPullParser.START_TAG -> {
              when (parser.name) {
                "tour" -> {
                  startNodeId = parser.getAttributeValue(null, "start")
                }
                "masternode" -> {
                  insideMasternode = true
                }
                "panorama" -> {
                  if (!insideMasternode) {
                    curId = parser.getAttributeValue(null, "id") ?: "node${nodes.size + 1}"
                    curTitle = ""
                    curDesc = ""
                    curPan = 0f
                    curTilt = 0f
                    curFov = 75f
                    curEquirect = null
                    curCubeFaces.clear()
                    curHotspots = mutableListOf()
                  }
                }
                "userdata" -> {
                  if (curId != null && !insideMasternode) {
                    curTitle = parser.getAttributeValue(null, "title") ?: curTitle
                    curDesc = parser.getAttributeValue(null, "description") ?: curDesc
                  }
                }
                "view", "start" -> {
                  if (curId != null && !insideMasternode) {
                    curPan = parser.getAttributeValue(null, "pan")?.toFloatOrNull() ?: curPan
                    curTilt = parser.getAttributeValue(null, "tilt")?.toFloatOrNull() ?: curTilt
                    curFov = parser.getAttributeValue(null, "fov")?.toFloatOrNull() ?: curFov
                  }
                }
                "input" -> {
                  if (curId != null && !insideMasternode) {
                    val eq = parser.getAttributeValue(null, "equirect")
                    if (!eq.isNullOrBlank()) {
                      resolvePath(rootDir, eq)?.let { curEquirect = it }
                    }
                    val levelTileUrl = parser.getAttributeValue(null, "leveltileurl")
                    if (!levelTileUrl.isNullOrBlank()) {
                      val faces = resolveCubeFacesFromPattern(rootDir, levelTileUrl, curId)
                      if (faces.size == 6) {
                        curCubeFaces.clear()
                        curCubeFaces.addAll(faces)
                      }
                    }
                    if (curCubeFaces.isEmpty()) {
                      for (i in 0..5) {
                        val tileAttr = parser.getAttributeValue(null, "tile${i}url")
                        if (!tileAttr.isNullOrBlank()) {
                          resolvePath(rootDir, tileAttr)?.let { curCubeFaces.add(it) }
                        }
                      }
                    }
                  }
                }
                "hotspot" -> {
                  if (curId != null && !insideMasternode) {
                    val hsId = parser.getAttributeValue(null, "id") ?: "hs_${curHotspots.size + 1}"
                    val pan = parser.getAttributeValue(null, "pan")?.toFloatOrNull() ?: 0f
                    val tilt = parser.getAttributeValue(null, "tilt")?.toFloatOrNull() ?: 0f
                    val title = parser.getAttributeValue(null, "title") ?: ""
                    val desc = parser.getAttributeValue(null, "description") ?: ""
                    val targetAttr = parser.getAttributeValue(null, "target")?.takeIf { it.isNotBlank() }
                    val urlAttr = parser.getAttributeValue(null, "url")?.takeIf { it.isNotBlank() }
                    val skin = parser.getAttributeValue(null, "skinid") ?: ""

                    // Pano2VR 8 encodes node links as url="{node3}"
                    val parsedNodeFromUrl = urlAttr
                      ?.trim()
                      ?.takeIf { it.startsWith("{") && it.endsWith("}") }
                      ?.removePrefix("{")
                      ?.removeSuffix("}")
                      ?.takeIf { it.isNotBlank() }

                    val resolvedTarget = targetAttr ?: parsedNodeFromUrl
                    val isLink = resolvedTarget != null || skin.contains("node", ignoreCase = true)

                    curHotspots.add(
                      HotspotItem(
                        id = hsId,
                        pan = pan,
                        tilt = tilt,
                        title = title.ifBlank {
                          if (resolvedTarget != null) "انتقال به $resolvedTarget" else "نقطه تعاملی"
                        },
                        description = desc,
                        targetNodeId = resolvedTarget,
                        isNodeLink = isLink,
                      )
                    )
                  }
                }
              }
            }
            XmlPullParser.END_TAG -> {
              when (parser.name) {
                "masternode" -> insideMasternode = false
                "panorama" -> {
                  if (curId != null && !insideMasternode) {
                    val thumb = File(rootDir, "images/thumb_img_${curId}.jpg")
                      .takeIf { it.exists() }?.absolutePath
                    nodes.add(
                      PanoNode(
                        id = curId!!,
                        title = curTitle.ifBlank { "نمای $curId" },
                        description = curDesc,
                        equirectPath = curEquirect,
                        cubeFacePaths = curCubeFaces.toList(),
                        thumbnailPath = thumb,
                        initialPan = curPan,
                        initialTilt = curTilt,
                        initialFov = curFov,
                        hotspots = curHotspots.toList(),
                      )
                    )
                    curId = null
                  }
                }
              }
            }
          }
          event = parser.next()
        }
      }
    }

    // Move <tour start="..."> node to index 0 so the tour starts on the author's start node
    if (!startNodeId.isNullOrBlank()) {
      val idx = nodes.indexOfFirst { it.id == startNodeId }
      if (idx > 0) {
        val startNode = nodes.removeAt(idx)
        nodes.add(0, startNode)
      }
    }
    return nodes
  }

  private fun resolveCubeFacesFromPattern(
    rootDir: File,
    pattern: String,
    nodeId: String,
  ): List<String> {
    val faces = mutableListOf<String>()
    for (c in 0..5) {
      val cfDir = File(rootDir, "tiles/$nodeId/cf_$c")
      if (cfDir.exists() && cfDir.isDirectory) {
        // Find highest resolution level directory (e.g. l_2 > l_1 > l_0)
        val levelDirs = cfDir.listFiles { f -> f.isDirectory && f.name.startsWith("l_") }
          ?.sortedByDescending { it.name.removePrefix("l_").toIntOrNull() ?: -1 }
          .orEmpty()

        val bestLevel = levelDirs.firstOrNull()
        if (bestLevel != null) {
          val colDirs = bestLevel.listFiles { f -> f.isDirectory && f.name.startsWith("c_") }
            ?.sortedBy { it.name.removePrefix("c_").toIntOrNull() ?: 0 }
            .orEmpty()
          if (colDirs.size <= 1) {
            val singleTile = bestLevel.walkTopDown().firstOrNull {
              it.isFile && (it.extension.equals("jpg", true) || it.extension.equals("jpeg", true) || it.extension.equals("png", true))
            }
            if (singleTile != null) {
              faces.add(singleTile.absolutePath)
              continue
            }
          } else {
            // Stitch multi-tile grid (c_X/tile_Y.jpg) at max quality into a cached face file
            val stitchedFile = File(cfDir, "stitched_${bestLevel.name}.png")
            if (stitchedFile.exists()) {
              faces.add(stitchedFile.absolutePath)
              continue
            }
            val stitched = stitchTileGrid(colDirs, stitchedFile)
            if (stitched != null) {
              faces.add(stitched.absolutePath)
              continue
            }
          }
        }
      }

      val candidate = pattern
        .replace("%c", c.toString())
        .replace("%l", "0")
        .replace("%x", "0")
        .replace("%y", "0")
        .replace("%n", nodeId)
      val direct = File(rootDir, candidate)
      if (direct.exists() && direct.isFile) {
        faces.add(direct.absolutePath)
      } else {
        val found = cfDir.walkTopDown().firstOrNull {
          it.isFile && (it.extension.equals("jpg", true) || it.extension.equals("jpeg", true) || it.extension.equals("png", true))
        }
        if (found != null) faces.add(found.absolutePath)
      }
    }
    return faces
  }

  private fun stitchTileGrid(colDirs: List<File>, outFile: File): File? {
    return runCatching {
      val grid = colDirs.map { col ->
        col.listFiles { f ->
          f.isFile && (f.extension.equals("jpg", true) || f.extension.equals("jpeg", true) || f.extension.equals("png", true))
        }?.sortedBy {
          it.nameWithoutExtension.removePrefix("tile_").toIntOrNull() ?: 0
        }.orEmpty()
      }.filter { it.isNotEmpty() }
      if (grid.isEmpty()) return null

      val opts = android.graphics.BitmapFactory.Options().apply {
        inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        inScaled = false
      }
      var totalW = 0
      var totalH = 0
      val colWidths = IntArray(grid.size)
      for (x in grid.indices) {
        val b = android.graphics.BitmapFactory.decodeFile(grid[x][0].absolutePath, opts) ?: return null
        colWidths[x] = b.width
        totalW += b.width
        if (x == 0) {
          for (y in grid[0].indices) {
            val by = if (y == 0) b else android.graphics.BitmapFactory.decodeFile(grid[0][y].absolutePath, opts)
            totalH += by?.height ?: 0
            if (y > 0) by?.recycle()
          }
        }
        b.recycle()
      }
      if (totalW <= 0 || totalH <= 0) return null

      val outBmp = android.graphics.Bitmap.createBitmap(totalW, totalH, android.graphics.Bitmap.Config.ARGB_8888)
      val canvas = android.graphics.Canvas(outBmp)
      var curX = 0
      for (x in grid.indices) {
        var curY = 0
        for (y in grid[x].indices) {
          val tileBmp = android.graphics.BitmapFactory.decodeFile(grid[x][y].absolutePath, opts) ?: continue
          canvas.drawBitmap(tileBmp, curX.toFloat(), curY.toFloat(), null)
          curY += tileBmp.height
          tileBmp.recycle()
        }
        curX += colWidths[x]
      }
      FileOutputStream(outFile).use { fos ->
        outBmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos)
      }
      outBmp.recycle()
      outFile
    }.getOrNull()
  }

  private fun resolvePath(rootDir: File, relative: String): String? {
    val direct = File(rootDir, relative)
    if (direct.exists() && direct.isFile) return direct.absolutePath
    val cleaned = relative.replace("%c", "0").replace("%n", "node1")
    val alt = File(rootDir, cleaned)
    if (alt.exists() && alt.isFile) return alt.absolutePath
    return null
  }

  fun toMetadataJson(pkg: GgpkgPackage): String {
    val root = JSONObject()
    root.put("id", pkg.id)
    root.put("title", pkg.title)
    root.put("subtitle", pkg.subtitle)
    root.put("author", pkg.author)
    root.put("version", pkg.version)
    root.put("type", pkg.type.name)
    root.put("createdDate", pkg.createdDate)
    root.put("isDefault", pkg.isDefault)
    root.put("archiveFileCount", pkg.archiveFileCount)
    root.put("totalSizeBytes", pkg.totalSizeBytes)
    return root.toString(2)
  }
}
