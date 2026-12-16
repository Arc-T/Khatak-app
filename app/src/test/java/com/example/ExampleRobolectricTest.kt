package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.GgpkgParser
import com.example.data.KhatakRepository
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

  @Test
  fun `app_name matches Khatak Viewer`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Khatak Viewer", appName)
  }

  @Test
  fun `seeds and parses render ggpkg offline with cubefaces and nodes`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = KhatakRepository(context)
    val packages = repo.loadAllPackages()

    assertEquals(1, packages.size)
    val pkg = packages.first()
    assertTrue(pkg.isDefault)
    assertEquals("render", pkg.title)
    assertEquals(4, pkg.nodes.size)
    // Start node from <tour start="node4">
    assertEquals("node4", pkg.nodes.first().id)
    assertTrue(pkg.nodes.all { it.cubeFacePaths.size == 6 })
    assertTrue(pkg.nodes.all { node -> node.cubeFacePaths.all { File(it).exists() } })
    assertTrue(pkg.previewImagePath != null && File(pkg.previewImagePath).exists())
    assertTrue(pkg.hasHtmlEntry)
  }

  @Test(expected = SecurityException::class)
  fun `rejects zip slip traversal in ggpkg archive`() {
    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      zos.putNextEntry(ZipEntry("../../evil.txt"))
      zos.write("bad".toByteArray())
      zos.closeEntry()
    }
    val tempDir = kotlin.io.path.createTempDirectory("zip_slip_test").toFile()
    try {
      GgpkgParser.extractArchive(ByteArrayInputStream(baos.toByteArray()), tempDir)
    } finally {
      tempDir.deleteRecursively()
    }
  }
}
