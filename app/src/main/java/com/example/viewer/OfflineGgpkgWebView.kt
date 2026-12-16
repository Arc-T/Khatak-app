package com.example.viewer

import android.annotation.SuppressLint
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OfflineGgpkgWebView(
  packageRootDir: String,
  entryRelativePath: String,
  modifier: Modifier = Modifier,
) {
  val rootFile = File(packageRootDir)
  val canonicalRoot = rootFile.canonicalPath
  val startUrl = "https://khatak.local/${entryRelativePath.trimStart('/')}"

  AndroidView(
    modifier = modifier,
    factory = { context ->
      WebView(context).apply {
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        webChromeClient = WebChromeClient()
        settings.apply {
          javaScriptEnabled = true
          domStorageEnabled = true
          allowFileAccess = true
          allowContentAccess = false
          cacheMode = WebSettings.LOAD_NO_CACHE
          useWideViewPort = true
          loadWithOverviewMode = true
          mediaPlaybackRequiresUserGesture = false
          mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }
        webViewClient = object : WebViewClient() {
          override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?,
          ): WebResourceResponse? {
            val url = request?.url ?: return null
            if (url.host != "khatak.local") {
              // Offline-only: return empty JS stub for external scripts (e.g., YouTube/Vimeo API in Pano2VR index.html)
              return WebResourceResponse(
                "application/javascript",
                "utf-8",
                200,
                "OK",
                mapOf("Access-Control-Allow-Origin" to "*"),
                ByteArrayInputStream("// offline stub".toByteArray()),
              )
            }
            val relPath = (url.path ?: "/").trimStart('/').ifBlank { entryRelativePath }
            val target = File(rootFile, relPath)
            val canonicalTarget = runCatching { target.canonicalPath }.getOrNull() ?: return null
            if (!canonicalTarget.startsWith(canonicalRoot + File.separator) && canonicalTarget != canonicalRoot) {
              return null
            }
            if (!target.exists() || !target.isFile) return null
            val mime = guessMimeType(target.name)
            val encoding = if (mime.startsWith("text/") || mime.contains("xml") || mime.contains("json") || mime.contains("javascript")) "utf-8" else null
            return WebResourceResponse(
              mime,
              encoding,
              200,
              "OK",
              mapOf("Access-Control-Allow-Origin" to "*"),
              FileInputStream(target),
            )
          }
        }
        loadUrl(startUrl)
      }
    },
    update = { webView ->
      if (webView.url != startUrl) {
        webView.loadUrl(startUrl)
      }
    },
  )
}

private fun guessMimeType(name: String): String {
  return when (name.substringAfterLast('.', "").lowercase()) {
    "html", "htm" -> "text/html"
    "js", "mjs" -> "application/javascript"
    "css" -> "text/css"
    "xml" -> "application/xml"
    "json" -> "application/json"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "svg" -> "image/svg+xml"
    "woff2" -> "font/woff2"
    "woff" -> "font/woff"
    "ttf" -> "font/ttf"
    "glb" -> "model/gltf-binary"
    "gltf" -> "model/gltf+json"
    "obj" -> "text/plain"
    "mp4" -> "video/mp4"
    else -> "application/octet-stream"
  }
}
