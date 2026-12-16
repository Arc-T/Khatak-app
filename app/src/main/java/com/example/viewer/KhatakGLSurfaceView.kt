package com.example.viewer

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.Mesh3DData
import com.example.model.RenderMode

@Composable
fun KhatakGLSurfaceView(
  modifier: Modifier = Modifier,
  renderMode: RenderMode,
  mesh: Mesh3DData?,
  panoramaImagePath: String?,
  cubeFacePaths: List<String>,
  initialPan: Float,
  initialTilt: Float,
  initialFov: Float,
  autoRotate: Boolean,
  gyroEnabled: Boolean,
  showGrid: Boolean,
  isDarkBackground: Boolean,
  resetSignal: Int,
  onCameraUpdated: (CameraSnapshot) -> Unit,
) {
  val context = LocalContext.current
  val renderer = remember {
    KhatakGLRenderer(onCameraUpdated = onCameraUpdated)
  }

  val glView = remember {
    object : GLSurfaceView(context) {
      private var lastX = 0f
      private var lastY = 0f
      private var isScaling = false

      private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
          override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            isScaling = true
            return true
          }

          override fun onScale(detector: ScaleGestureDetector): Boolean {
            renderer.onZoom(detector.scaleFactor)
            return true
          }

          override fun onScaleEnd(detector: ScaleGestureDetector) {
            isScaling = false
          }
        },
      )

      override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
          MotionEvent.ACTION_DOWN -> {
            lastX = event.x
            lastY = event.y
            parent?.requestDisallowInterceptTouchEvent(true)
          }
          MotionEvent.ACTION_MOVE -> {
            if (!isScaling && event.pointerCount == 1) {
              val dx = event.x - lastX
              val dy = event.y - lastY
              renderer.onDrag(dx, dy)
            }
            lastX = event.x
            lastY = event.y
          }
          MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
            parent?.requestDisallowInterceptTouchEvent(false)
          }
        }
        return true
      }
    }.apply {
      setEGLContextClientVersion(2)
      setEGLConfigChooser(8, 8, 8, 8, 16, 0)
      holder.setFormat(android.graphics.PixelFormat.RGBA_8888)
      setRenderer(renderer)
      setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY)
    }
  }

  renderer.renderMode = renderMode
  renderer.autoRotate = autoRotate
  renderer.showGrid = showGrid
  renderer.isDarkBackground = isDarkBackground

  DisposableEffect(mesh) {
    renderer.setMesh(mesh)
    onDispose {}
  }

  DisposableEffect(panoramaImagePath, cubeFacePaths, initialPan, initialTilt, initialFov) {
    renderer.setPanoramaSources(
      equirectPath = panoramaImagePath,
      cubeFacePaths = cubeFacePaths,
      initialPan = initialPan,
      initialTilt = initialTilt,
      initialFov = initialFov,
    )
    onDispose {}
  }

  DisposableEffect(resetSignal) {
    if (resetSignal > 0) {
      renderer.resetCamera(initialPan, initialTilt, initialFov)
    }
    onDispose {}
  }

  DisposableEffect(gyroEnabled) {
    val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    val gyro = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    var lastNs = 0L
    val listener = object : SensorEventListener {
      override fun onSensorChanged(event: SensorEvent) {
        if (lastNs != 0L) {
          val dt = (event.timestamp - lastNs) / 1_000_000_000f
          if (dt in 0f..0.2f) {
            val dYaw = Math.toDegrees((event.values[1] * dt).toDouble()).toFloat()
            val dPitch = Math.toDegrees((event.values[0] * dt).toDouble()).toFloat()
            renderer.onGyroDelta(dYaw, dPitch)
          }
        }
        lastNs = event.timestamp
      }

      override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    if (gyroEnabled && gyro != null) {
      sensorManager.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME)
    }
    onDispose {
      sensorManager?.unregisterListener(listener)
    }
  }

  DisposableEffect(glView) {
    glView.onResume()
    onDispose {
      glView.onPause()
    }
  }

  AndroidView(
    factory = { glView },
    modifier = modifier,
  )
}
