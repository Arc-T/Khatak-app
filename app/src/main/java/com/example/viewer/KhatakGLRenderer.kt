package com.example.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import com.example.model.Mesh3DData
import com.example.model.RenderMode
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

data class CameraSnapshot(
  val yawDeg: Float,
  val pitchDeg: Float,
  val fovDeg: Float,
  val distance: Float,
  val viewWidth: Int,
  val viewHeight: Int,
)

class KhatakGLRenderer(
  private val onCameraUpdated: (CameraSnapshot) -> Unit = {},
) : GLSurfaceView.Renderer {

  private var width = 1
  private var height = 1

  @Volatile var renderMode: RenderMode = RenderMode.SHADED
  @Volatile var autoRotate: Boolean = true
  @Volatile var showGrid: Boolean = true
  @Volatile var isDarkBackground: Boolean = false

  @Volatile private var yawDeg: Float = 28f
  @Volatile private var pitchDeg: Float = 16f
  @Volatile private var distance: Float = 3.6f
  @Volatile private var fovDeg: Float = 75f

  @Volatile private var pendingMesh: Mesh3DData? = null
  @Volatile private var meshDirty = false

  @Volatile private var pendingPanoramaPath: String? = null
  @Volatile private var pendingCubeFacePaths: List<String> = emptyList()
  @Volatile private var panoramaDirty = false

  private val projectionMatrix = FloatArray(16)
  private val viewMatrix = FloatArray(16)
  private val modelMatrix = FloatArray(16)
  private val mvpMatrix = FloatArray(16)
  private val mvMatrix = FloatArray(16)

  // Mesh buffers
  private var meshPosBuf: FloatBuffer? = null
  private var meshNormBuf: FloatBuffer? = null
  private var meshWireBuf: FloatBuffer? = null
  private var meshVertexCount = 0
  private var meshWireVertexCount = 0

  // Studio floor grid buffer
  private var gridBuf: FloatBuffer? = null
  private var gridVertexCount = 0

  // Equirectangular sphere buffers
  private var spherePosBuf: FloatBuffer? = null
  private var sphereUvBuf: FloatBuffer? = null
  private var sphereIdxBuf: ShortBuffer? = null
  private var sphereIndexCount = 0
  private var panoTextureId = 0

  // 6-face Cubemap buffers (for Pano2VR cf_0..cf_5 packages)
  private val cubeFacePosBufs = arrayOfNulls<FloatBuffer>(6)
  private var cubeFaceUvBuf: FloatBuffer? = null
  private var cubeFaceIdxBuf: ShortBuffer? = null
  private val cubeFaceTexIds = IntArray(6)
  private var useCubemap = false

  // Shader programs
  private var meshProgram = 0
  private var wireProgram = 0
  private var panoProgram = 0

  private var maxTextureSize = 2048
  private var supportsNpotMipmap = false
  private var supportsAnisotropy = false
  private var maxAnisotropy = 1f

  private var lastFrameMs = System.currentTimeMillis()

  fun setMesh(mesh: Mesh3DData?) {
    pendingMesh = mesh
    meshDirty = true
  }

  fun setPanoramaSources(
    equirectPath: String?,
    cubeFacePaths: List<String>,
    initialPan: Float = 0f,
    initialTilt: Float = 0f,
    initialFov: Float = 75f,
  ) {
    pendingPanoramaPath = equirectPath
    pendingCubeFacePaths = cubeFacePaths
    panoramaDirty = true
    yawDeg = initialPan
    pitchDeg = initialTilt
    fovDeg = initialFov.coerceIn(35f, 80f)
  }

  fun resetCamera(defaultPan: Float = 28f, defaultTilt: Float = 16f, defaultFov: Float = 75f) {
    if (renderMode == RenderMode.PANORAMA_360) {
      yawDeg = defaultPan
      pitchDeg = defaultTilt
      fovDeg = defaultFov.coerceIn(35f, 80f)
    } else {
      yawDeg = 28f
      pitchDeg = 16f
      distance = 3.6f
    }
  }

  fun onDrag(dx: Float, dy: Float) {
    val sens = if (renderMode == RenderMode.PANORAMA_360) 0.16f else 0.35f
    if (renderMode == RenderMode.PANORAMA_360) {
      yawDeg -= dx * sens
      pitchDeg = (pitchDeg + dy * sens).coerceIn(-82f, 82f)
    } else {
      yawDeg += dx * sens
      pitchDeg = (pitchDeg + dy * sens).coerceIn(-80f, 80f)
    }
  }

  fun onGyroDelta(dYawDeg: Float, dPitchDeg: Float) {
    yawDeg += dYawDeg
    pitchDeg = (pitchDeg + dPitchDeg).coerceIn(-82f, 82f)
  }

  fun onZoom(scaleFactor: Float) {
    if (renderMode == RenderMode.PANORAMA_360) {
      fovDeg = (fovDeg / scaleFactor).coerceIn(35f, 110f)
    } else {
      distance = (distance / scaleFactor).coerceIn(1.5f, 7.5f)
    }
  }

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    val maxTex = IntArray(1)
    GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTex, 0)
    maxTextureSize = maxTex[0].coerceAtLeast(2048)

    val extensions = GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty()
    val version = GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
    supportsNpotMipmap = extensions.contains("GL_OES_texture_npot") || version.contains("OpenGL ES 3")
    supportsAnisotropy = extensions.contains("GL_EXT_texture_filter_anisotropic")
    if (supportsAnisotropy) {
      val aniso = FloatArray(1)
      GLES20.glGetFloatv(0x84FF /* GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT */, aniso, 0)
      maxAnisotropy = aniso[0].coerceIn(1f, 8f)
    }

    meshProgram = createProgram(MESH_VERT, MESH_FRAG)
    wireProgram = createProgram(WIRE_VERT, WIRE_FRAG)
    panoProgram = createProgram(PANO_VERT, PANO_FRAG)
    buildGrid()
    buildSphere(64, 96)
    buildCubeFaces()
    meshDirty = true
    panoramaDirty = true
  }

  override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
    this.width = max(1, width)
    this.height = max(1, height)
    GLES20.glViewport(0, 0, this.width, this.height)
  }

  override fun onDrawFrame(gl: GL10?) {
    val now = System.currentTimeMillis()
    val dt = ((now - lastFrameMs).coerceIn(0L, 100L)) / 1000f
    lastFrameMs = now

    if (autoRotate) {
      val speed = if (renderMode == RenderMode.PANORAMA_360) 6.5f else 18f
      yawDeg = (yawDeg + speed * dt) % 360f
    }

    if (meshDirty) {
      meshDirty = false
      uploadMesh(pendingMesh)
    }
    if (panoramaDirty) {
      panoramaDirty = false
      if (pendingCubeFacePaths.size == 6) {
        uploadCubemapTextures(pendingCubeFacePaths)
      } else {
        useCubemap = false
        uploadPanoramaTexture(pendingPanoramaPath)
      }
    }

    val dark = isDarkBackground || renderMode == RenderMode.XRAY || renderMode == RenderMode.PANORAMA_360
    if (dark) {
      GLES20.glClearColor(0.055f, 0.065f, 0.08f, 1f)
    } else {
      GLES20.glClearColor(0.965f, 0.96f, 0.945f, 1f)
    }
    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

    val aspect = width.toFloat() / height.toFloat()

    if (renderMode == RenderMode.PANORAMA_360) {
      drawPanorama(aspect)
    } else {
      drawMeshScene(aspect, dark)
    }

    onCameraUpdated(
      CameraSnapshot(
        yawDeg = yawDeg,
        pitchDeg = pitchDeg,
        fovDeg = fovDeg,
        distance = distance,
        viewWidth = width,
        viewHeight = height,
      )
    )
  }

  private fun drawPanorama(aspect: Float) {
    GLES20.glDisable(GLES20.GL_DEPTH_TEST)
    GLES20.glDisable(GLES20.GL_BLEND)

    Matrix.perspectiveM(projectionMatrix, 0, fovDeg, aspect, 0.1f, 50f)
    val yawRad = Math.toRadians(yawDeg.toDouble())
    val pitchRad = Math.toRadians(pitchDeg.toDouble())
    val lookX = (cos(pitchRad) * sin(yawRad)).toFloat()
    val lookY = sin(pitchRad).toFloat()
    val lookZ = (cos(pitchRad) * cos(yawRad)).toFloat()

    Matrix.setLookAtM(viewMatrix, 0, 0f, 0f, 0f, lookX, lookY, lookZ, 0f, 1f, 0f)
    Matrix.setIdentityM(modelMatrix, 0)
    Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)

    GLES20.glUseProgram(panoProgram)
    val posHandle = GLES20.glGetAttribLocation(panoProgram, "aPosition")
    val uvHandle = GLES20.glGetAttribLocation(panoProgram, "aTexCoord")
    val mvpHandle = GLES20.glGetUniformLocation(panoProgram, "uMVP")
    val texHandle = GLES20.glGetUniformLocation(panoProgram, "uTexture")

    GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
    GLES20.glUniform1i(texHandle, 0)
    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)

    if (useCubemap) {
      val uvBuf = cubeFaceUvBuf ?: return
      val idxBuf = cubeFaceIdxBuf ?: return
      GLES20.glEnableVertexAttribArray(posHandle)
      GLES20.glEnableVertexAttribArray(uvHandle)
      GLES20.glVertexAttribPointer(uvHandle, 2, GLES20.GL_FLOAT, false, 0, uvBuf)
      for (face in 0..5) {
        val texId = cubeFaceTexIds[face]
        val posBuf = cubeFacePosBufs[face]
        if (texId != 0 && posBuf != null) {
          GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
          GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, posBuf)
          GLES20.glDrawElements(GLES20.GL_TRIANGLES, 6, GLES20.GL_UNSIGNED_SHORT, idxBuf)
        }
      }
      GLES20.glDisableVertexAttribArray(posHandle)
      GLES20.glDisableVertexAttribArray(uvHandle)
    } else if (panoTextureId != 0 && spherePosBuf != null && sphereIdxBuf != null) {
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, panoTextureId)
      GLES20.glEnableVertexAttribArray(posHandle)
      GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, spherePosBuf)
      GLES20.glEnableVertexAttribArray(uvHandle)
      GLES20.glVertexAttribPointer(uvHandle, 2, GLES20.GL_FLOAT, false, 0, sphereUvBuf)
      GLES20.glDrawElements(GLES20.GL_TRIANGLES, sphereIndexCount, GLES20.GL_UNSIGNED_SHORT, sphereIdxBuf)
      GLES20.glDisableVertexAttribArray(posHandle)
      GLES20.glDisableVertexAttribArray(uvHandle)
    }

    GLES20.glEnable(GLES20.GL_DEPTH_TEST)
  }

  private fun drawMeshScene(aspect: Float, dark: Boolean) {
    Matrix.perspectiveM(projectionMatrix, 0, 48f, aspect, 0.1f, 50f)
    val yawRad = Math.toRadians(yawDeg.toDouble())
    val pitchRad = Math.toRadians(pitchDeg.toDouble())
    val camX = (distance * cos(pitchRad) * sin(yawRad)).toFloat()
    val camY = (distance * sin(pitchRad)).toFloat()
    val camZ = (distance * cos(pitchRad) * cos(yawRad)).toFloat()

    Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, 0f, 0f, 0f, 0f, 1f, 0f)
    Matrix.setIdentityM(modelMatrix, 0)
    Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
    Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, mvMatrix, 0)

    if (showGrid && gridBuf != null) {
      drawLines(
        buf = gridBuf!!,
        count = gridVertexCount,
        r = if (dark) 0.22f else 0.78f,
        g = if (dark) 0.30f else 0.76f,
        b = if (dark) 0.36f else 0.72f,
        a = 0.55f,
      )
    }

    if (meshVertexCount == 0 || meshPosBuf == null) return

    when (renderMode) {
      RenderMode.SHADED -> {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
        drawShadedMesh(xray = false, dark = dark)
      }
      RenderMode.WIREFRAME -> {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(true)
        meshWireBuf?.let {
          drawLines(
            buf = it,
            count = meshWireVertexCount,
            r = if (dark) 0.08f else 0.07f,
            g = if (dark) 0.78f else 0.45f,
            b = if (dark) 0.85f else 0.56f,
            a = 1.0f,
          )
        }
      }
      RenderMode.XRAY -> {
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        drawShadedMesh(xray = true, dark = true)
        meshWireBuf?.let {
          drawLines(buf = it, count = meshWireVertexCount, r = 0.12f, g = 0.82f, b = 0.92f, a = 0.42f)
        }
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
      }
      RenderMode.PANORAMA_360 -> Unit
    }
  }

  private fun drawShadedMesh(xray: Boolean, dark: Boolean) {
    val posBuf = meshPosBuf ?: return
    val normBuf = meshNormBuf ?: return

    GLES20.glUseProgram(meshProgram)
    val posHandle = GLES20.glGetAttribLocation(meshProgram, "aPosition")
    val normHandle = GLES20.glGetAttribLocation(meshProgram, "aNormal")
    val mvpHandle = GLES20.glGetUniformLocation(meshProgram, "uMVP")
    val modelHandle = GLES20.glGetUniformLocation(meshProgram, "uModel")
    val baseColorHandle = GLES20.glGetUniformLocation(meshProgram, "uBaseColor")
    val accentHandle = GLES20.glGetUniformLocation(meshProgram, "uAccentColor")
    val alphaHandle = GLES20.glGetUniformLocation(meshProgram, "uAlpha")

    GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
    GLES20.glUniformMatrix4fv(modelHandle, 1, false, modelMatrix, 0)
    if (xray) {
      GLES20.glUniform3f(baseColorHandle, 0.05f, 0.48f, 0.58f)
      GLES20.glUniform3f(accentHandle, 0.25f, 0.92f, 1.0f)
      GLES20.glUniform1f(alphaHandle, 0.34f)
    } else if (dark) {
      GLES20.glUniform3f(baseColorHandle, 0.84f, 0.83f, 0.80f)
      GLES20.glUniform3f(accentHandle, 0.08f, 0.72f, 0.82f)
      GLES20.glUniform1f(alphaHandle, 1.0f)
    } else {
      GLES20.glUniform3f(baseColorHandle, 0.16f, 0.18f, 0.20f)
      GLES20.glUniform3f(accentHandle, 0.06f, 0.46f, 0.56f)
      GLES20.glUniform1f(alphaHandle, 1.0f)
    }

    GLES20.glEnableVertexAttribArray(posHandle)
    GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, posBuf)
    GLES20.glEnableVertexAttribArray(normHandle)
    GLES20.glVertexAttribPointer(normHandle, 3, GLES20.GL_FLOAT, false, 0, normBuf)

    GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, meshVertexCount)

    GLES20.glDisableVertexAttribArray(posHandle)
    GLES20.glDisableVertexAttribArray(normHandle)
  }

  private fun drawLines(buf: FloatBuffer, count: Int, r: Float, g: Float, b: Float, a: Float) {
    GLES20.glUseProgram(wireProgram)
    val posHandle = GLES20.glGetAttribLocation(wireProgram, "aPosition")
    val mvpHandle = GLES20.glGetUniformLocation(wireProgram, "uMVP")
    val colorHandle = GLES20.glGetUniformLocation(wireProgram, "uColor")

    GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
    GLES20.glUniform4f(colorHandle, r, g, b, a)
    GLES20.glEnableVertexAttribArray(posHandle)
    GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 0, buf)
    GLES20.glDrawArrays(GLES20.GL_LINES, 0, count)
    GLES20.glDisableVertexAttribArray(posHandle)
  }

  private fun uploadMesh(mesh: Mesh3DData?) {
    if (mesh == null || mesh.vertexCount == 0) {
      meshVertexCount = 0
      meshWireVertexCount = 0
      return
    }
    meshPosBuf = toFloatBuffer(mesh.positions)
    meshNormBuf = toFloatBuffer(mesh.normals)
    meshVertexCount = mesh.vertexCount

    val triCount = mesh.triangleCount
    val step = max(1, triCount / 6000)
    val sampledTris = (triCount + step - 1) / step
    val wireFloats = FloatArray(sampledTris * 6 * 3)
    var wIdx = 0
    var t = 0
    while (t < triCount) {
      val base = t * 9
      val x0 = mesh.positions[base]; val y0 = mesh.positions[base + 1]; val z0 = mesh.positions[base + 2]
      val x1 = mesh.positions[base + 3]; val y1 = mesh.positions[base + 4]; val z1 = mesh.positions[base + 5]
      val x2 = mesh.positions[base + 6]; val y2 = mesh.positions[base + 7]; val z2 = mesh.positions[base + 8]
      wireFloats[wIdx++] = x0; wireFloats[wIdx++] = y0; wireFloats[wIdx++] = z0
      wireFloats[wIdx++] = x1; wireFloats[wIdx++] = y1; wireFloats[wIdx++] = z1
      wireFloats[wIdx++] = x1; wireFloats[wIdx++] = y1; wireFloats[wIdx++] = z1
      wireFloats[wIdx++] = x2; wireFloats[wIdx++] = y2; wireFloats[wIdx++] = z2
      wireFloats[wIdx++] = x2; wireFloats[wIdx++] = y2; wireFloats[wIdx++] = z2
      wireFloats[wIdx++] = x0; wireFloats[wIdx++] = y0; wireFloats[wIdx++] = z0
      t += step
    }
    meshWireBuf = toFloatBuffer(wireFloats.copyOf(wIdx))
    meshWireVertexCount = wIdx / 3
  }

  private fun uploadCubemapTextures(paths: List<String>) {
    if (paths.size != 6) return
    val existing = cubeFaceTexIds.filter { it != 0 }.toIntArray()
    if (existing.isNotEmpty()) {
      GLES20.glDeleteTextures(existing.size, existing, 0)
    }
    val faceLimit = maxTextureSize.coerceAtMost(4096)
    GLES20.glGenTextures(6, cubeFaceTexIds, 0)
    for (i in 0..5) {
      val bmp = decodeFullQualityBitmap(paths[i], faceLimit, faceLimit) ?: continue
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, cubeFaceTexIds[i])
      configureHighQualityTexture(bmp, wrapRepeatS = false)
      GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
      if (canGenerateMipmap(bmp)) {
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
      }
      bmp.recycle()
    }
    useCubemap = true
  }

  private fun uploadPanoramaTexture(path: String?) {
    if (path.isNullOrBlank()) return
    val file = File(path)
    if (!file.exists()) return
    val maxW = maxTextureSize.coerceAtMost(8192)
    val maxH = maxTextureSize.coerceAtMost(4096)
    val bmp = decodeFullQualityBitmap(path, maxW, maxH) ?: return

    if (panoTextureId != 0) {
      GLES20.glDeleteTextures(1, intArrayOf(panoTextureId), 0)
      panoTextureId = 0
    }
    val texIds = IntArray(1)
    GLES20.glGenTextures(1, texIds, 0)
    panoTextureId = texIds[0]
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, panoTextureId)
    configureHighQualityTexture(bmp, wrapRepeatS = true)
    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
    if (canGenerateMipmap(bmp)) {
      GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
    }
    bmp.recycle()
  }

  private fun canGenerateMipmap(bmp: Bitmap): Boolean {
    val isPot = (bmp.width and (bmp.width - 1)) == 0 && (bmp.height and (bmp.height - 1)) == 0
    return isPot || supportsNpotMipmap
  }

  private fun configureHighQualityTexture(bmp: Bitmap, wrapRepeatS: Boolean) {
    val minFilter = if (canGenerateMipmap(bmp)) GLES20.GL_LINEAR_MIPMAP_LINEAR else GLES20.GL_LINEAR
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, minFilter)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
    GLES20.glTexParameteri(
      GLES20.GL_TEXTURE_2D,
      GLES20.GL_TEXTURE_WRAP_S,
      if (wrapRepeatS) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE,
    )
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    if (supportsAnisotropy && maxAnisotropy > 1f) {
      GLES20.glTexParameterf(GLES20.GL_TEXTURE_2D, 0x84FE /* GL_TEXTURE_MAX_ANISOTROPY_EXT */, maxAnisotropy)
    }
  }

  private fun decodeFullQualityBitmap(path: String, maxW: Int, maxH: Int): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, opts)
    var sample = 1
    while (opts.outWidth / sample > maxW || opts.outHeight / sample > maxH) {
      sample *= 2
    }
    val loadOpts = BitmapFactory.Options().apply {
      inSampleSize = sample
      inPreferredConfig = Bitmap.Config.ARGB_8888
      inScaled = false
      inDither = false
    }
    return BitmapFactory.decodeFile(path, loadOpts)
  }

  private fun buildCubeFaces() {
    val s = 10f
    // Order: top-left, top-right, bottom-right, bottom-left when looking from origin
    val faces = arrayOf(
      // cf_0: Front (+Z)
      floatArrayOf( s,  s,  s,  -s,  s,  s,  -s, -s,  s,   s, -s,  s),
      // cf_1: Right (-X)
      floatArrayOf(-s,  s,  s,  -s,  s, -s,  -s, -s, -s,  -s, -s,  s),
      // cf_2: Back (-Z)
      floatArrayOf(-s,  s, -s,   s,  s, -s,   s, -s, -s,  -s, -s, -s),
      // cf_3: Left (+X)
      floatArrayOf( s,  s, -s,   s,  s,  s,   s, -s,  s,   s, -s, -s),
      // cf_4: Top (+Y)
      floatArrayOf( s,  s, -s,  -s,  s, -s,  -s,  s,  s,   s,  s,  s),
      // cf_5: Bottom (-Y)
      floatArrayOf( s, -s,  s,  -s, -s,  s,  -s, -s, -s,   s, -s, -s),
    )
    for (i in 0..5) {
      cubeFacePosBufs[i] = toFloatBuffer(faces[i])
    }
    cubeFaceUvBuf = toFloatBuffer(
      floatArrayOf(
        0f, 0f,
        1f, 0f,
        1f, 1f,
        0f, 1f,
      )
    )
    val idx = shortArrayOf(0, 1, 2, 0, 2, 3)
    cubeFaceIdxBuf = ByteBuffer.allocateDirect(idx.size * 2)
      .order(ByteOrder.nativeOrder())
      .asShortBuffer()
      .apply {
        put(idx)
        position(0)
      }
  }

  private fun buildGrid() {
    val lines = ArrayList<Float>()
    val y = -1.05f
    val half = 2.5f
    val steps = 10
    for (i in 0..steps) {
      val t = -half + (i.toFloat() / steps) * (half * 2f)
      lines.add(t); lines.add(y); lines.add(-half)
      lines.add(t); lines.add(y); lines.add(half)
      lines.add(-half); lines.add(y); lines.add(t)
      lines.add(half); lines.add(y); lines.add(t)
    }
    gridBuf = toFloatBuffer(lines.toFloatArray())
    gridVertexCount = lines.size / 3
  }

  private fun buildSphere(stacks: Int, slices: Int) {
    val verts = ArrayList<Float>()
    val uvs = ArrayList<Float>()
    val indices = ArrayList<Short>()
    val r = 10f

    for (i in 0..stacks) {
      val v = i.toFloat() / stacks
      val phi = (0.5f - v) * Math.PI
      val y = (r * sin(phi)).toFloat()
      val cosPhi = cos(phi)
      for (j in 0..slices) {
        val u = j.toFloat() / slices
        val theta = (u - 0.5f) * 2.0 * Math.PI
        val x = (r * cosPhi * sin(theta)).toFloat()
        val z = (r * cosPhi * cos(theta)).toFloat()
        verts.add(x); verts.add(y); verts.add(z)
        uvs.add(1f - u); uvs.add(v)
      }
    }

    val stride = slices + 1
    for (i in 0 until stacks) {
      for (j in 0 until slices) {
        val p1 = (i * stride + j).toShort()
        val p2 = ((i + 1) * stride + j).toShort()
        val p3 = ((i + 1) * stride + j + 1).toShort()
        val p4 = (i * stride + j + 1).toShort()
        indices.add(p1); indices.add(p2); indices.add(p4)
        indices.add(p2); indices.add(p3); indices.add(p4)
      }
    }

    spherePosBuf = toFloatBuffer(verts.toFloatArray())
    sphereUvBuf = toFloatBuffer(uvs.toFloatArray())
    val idxArr = indices.toShortArray()
    sphereIdxBuf = ByteBuffer.allocateDirect(idxArr.size * 2)
      .order(ByteOrder.nativeOrder())
      .asShortBuffer()
      .apply {
        put(idxArr)
        position(0)
      }
    sphereIndexCount = idxArr.size
  }

  private fun toFloatBuffer(data: FloatArray): FloatBuffer {
    return ByteBuffer.allocateDirect(data.size * 4)
      .order(ByteOrder.nativeOrder())
      .asFloatBuffer()
      .apply {
        put(data)
        position(0)
      }
  }

  private fun createProgram(vertSrc: String, fragSrc: String): Int {
    val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc)
    val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
    val prog = GLES20.glCreateProgram()
    GLES20.glAttachShader(prog, vs)
    GLES20.glAttachShader(prog, fs)
    GLES20.glLinkProgram(prog)
    return prog
  }

  private fun compileShader(type: Int, src: String): Int {
    val shader = GLES20.glCreateShader(type)
    GLES20.glShaderSource(shader, src)
    GLES20.glCompileShader(shader)
    return shader
  }

  companion object {
    fun projectHotspot(
      panDeg: Float,
      tiltDeg: Float,
      camera: CameraSnapshot,
    ): Pair<Float, Float>? {
      if (camera.viewWidth <= 0 || camera.viewHeight <= 0) return null
      val aspect = camera.viewWidth.toFloat() / camera.viewHeight.toFloat()
      val proj = FloatArray(16)
      val view = FloatArray(16)
      val vp = FloatArray(16)
      Matrix.perspectiveM(proj, 0, camera.fovDeg, aspect, 0.1f, 50f)

      val yawRad = Math.toRadians(camera.yawDeg.toDouble())
      val pitchRad = Math.toRadians(camera.pitchDeg.toDouble())
      val lx = (cos(pitchRad) * sin(yawRad)).toFloat()
      val ly = sin(pitchRad).toFloat()
      val lz = (cos(pitchRad) * cos(yawRad)).toFloat()
      Matrix.setLookAtM(view, 0, 0f, 0f, 0f, lx, ly, lz, 0f, 1f, 0f)
      Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

      val hPan = Math.toRadians(panDeg.toDouble())
      val hTilt = Math.toRadians(tiltDeg.toDouble())
      val world = floatArrayOf(
        (8f * cos(hTilt) * sin(hPan)).toFloat(),
        (8f * sin(hTilt)).toFloat(),
        (8f * cos(hTilt) * cos(hPan)).toFloat(),
        1f,
      )
      val clip = FloatArray(4)
      Matrix.multiplyMV(clip, 0, vp, 0, world, 0)
      if (clip[3] <= 0.01f) return null
      val ndcX = clip[0] / clip[3]
      val ndcY = clip[1] / clip[3]
      if (ndcX < -1.1f || ndcX > 1.1f || ndcY < -1.1f || ndcY > 1.1f) return null
      val sx = (ndcX + 1f) * 0.5f * camera.viewWidth
      val sy = (1f - ndcY) * 0.5f * camera.viewHeight
      return sx to sy
    }

    private const val MESH_VERT = """
      uniform mat4 uMVP;
      uniform mat4 uModel;
      attribute vec4 aPosition;
      attribute vec3 aNormal;
      varying vec3 vNormal;
      varying vec3 vPos;
      void main() {
        gl_Position = uMVP * aPosition;
        vNormal = normalize(mat3(uModel) * aNormal);
        vPos = vec3(uModel * aPosition);
      }
    """

    private const val MESH_FRAG = """
      precision mediump float;
      uniform vec3 uBaseColor;
      uniform vec3 uAccentColor;
      uniform float uAlpha;
      varying vec3 vNormal;
      varying vec3 vPos;
      void main() {
        vec3 n = normalize(vNormal);
        vec3 keyDir = normalize(vec3(0.6, 0.85, 0.55));
        vec3 rimDir = normalize(vec3(-0.7, 0.35, -0.6));
        float diffKey = max(dot(n, keyDir), 0.0);
        float diffRim = max(dot(n, rimDir), 0.0);
        vec3 halfVec = normalize(keyDir + normalize(-vPos + vec3(0.0, 0.0, 3.5)));
        float spec = pow(max(dot(n, halfVec), 0.0), 28.0) * 0.35;
        vec3 color = uBaseColor * (0.34 + 0.62 * diffKey) + uAccentColor * (0.28 * diffRim + spec);
        gl_FragColor = vec4(color, uAlpha);
      }
    """

    private const val WIRE_VERT = """
      uniform mat4 uMVP;
      attribute vec4 aPosition;
      void main() {
        gl_Position = uMVP * aPosition;
      }
    """

    private const val WIRE_FRAG = """
      precision mediump float;
      uniform vec4 uColor;
      void main() {
        gl_FragColor = uColor;
      }
    """

    private const val PANO_VERT = """
      uniform mat4 uMVP;
      attribute vec4 aPosition;
      attribute vec2 aTexCoord;
      varying vec2 vTexCoord;
      void main() {
        gl_Position = uMVP * aPosition;
        vTexCoord = aTexCoord;
      }
    """

    private const val PANO_FRAG = """
      precision mediump float;
      uniform sampler2D uTexture;
      varying vec2 vTexCoord;
      void main() {
        gl_FragColor = texture2D(uTexture, vTexCoord);
      }
    """
  }
}
