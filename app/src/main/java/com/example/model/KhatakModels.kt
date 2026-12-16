package com.example.model

enum class PackageType {
  PANO_360,
  OBJECT_3D,
  HYBRID_GGPKG,
  MESH_3D,
}

enum class RenderMode {
  SHADED,
  WIREFRAME,
  XRAY,
  PANORAMA_360,
}

enum class ThemePreference {
  LIGHT,
  DARK,
  SYSTEM,
}

data class HotspotItem(
  val id: String,
  val pan: Float,
  val tilt: Float,
  val title: String,
  val description: String,
  val targetNodeId: String?,
  val isNodeLink: Boolean,
)

data class PanoNode(
  val id: String,
  val title: String,
  val description: String,
  val equirectPath: String?,
  val cubeFacePaths: List<String> = emptyList(),
  val thumbnailPath: String? = null,
  val initialPan: Float = 0f,
  val initialTilt: Float = 0f,
  val initialFov: Float = 75f,
  val hotspots: List<HotspotItem> = emptyList(),
)

data class GgpkgPackage(
  val id: String,
  val title: String,
  val subtitle: String,
  val author: String,
  val version: String,
  val type: PackageType,
  val createdDate: String,
  val isDefault: Boolean,
  val rootDirPath: String,
  val previewImagePath: String?,
  val hasHtmlEntry: Boolean,
  val htmlEntryRelativePath: String?,
  val nodes: List<PanoNode>,
  val modelFilePath: String?,
  val modelFormat: String?,
  val archiveFileCount: Int,
  val totalSizeBytes: Long,
  val fileTreePreview: List<String> = emptyList(),
)

data class Mesh3DData(
  val positions: FloatArray,
  val normals: FloatArray,
  val vertexCount: Int,
  val triangleCount: Int,
  val sourceName: String,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is Mesh3DData) return false
    return sourceName == other.sourceName && vertexCount == other.vertexCount
  }

  override fun hashCode(): Int = sourceName.hashCode() * 31 + vertexCount
}
