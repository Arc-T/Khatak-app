package com.example.data

import com.example.model.Mesh3DData
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.sqrt
import org.json.JSONObject

object MeshParser {

  fun parseObj(inputStream: InputStream, sourceName: String): Mesh3DData {
    val rawPositions = ArrayList<Float>(1024)
    val rawNormals = ArrayList<Float>(1024)
    val triPos = ArrayList<Float>(2048)
    val triNorm = ArrayList<Float>(2048)

    BufferedReader(InputStreamReader(inputStream)).use { reader ->
      var line: String?
      while (reader.readLine().also { line = it } != null) {
        val trimmed = line?.trim() ?: continue
        if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
        val parts = trimmed.split(Regex("\\s+"))
        when (parts[0]) {
          "v" -> {
            if (parts.size >= 4) {
              rawPositions.add(parts[1].toFloatOrNull() ?: 0f)
              rawPositions.add(parts[2].toFloatOrNull() ?: 0f)
              rawPositions.add(parts[3].toFloatOrNull() ?: 0f)
            }
          }
          "vn" -> {
            if (parts.size >= 4) {
              rawNormals.add(parts[1].toFloatOrNull() ?: 0f)
              rawNormals.add(parts[2].toFloatOrNull() ?: 1f)
              rawNormals.add(parts[3].toFloatOrNull() ?: 0f)
            }
          }
          "f" -> {
            if (parts.size >= 4) {
              val faceVerts = ArrayList<Pair<Int, Int>>(parts.size - 1)
              val totalPos = rawPositions.size / 3
              val totalNorm = rawNormals.size / 3
              for (i in 1 until parts.size) {
                val comps = parts[i].split("/")
                var pIdx = comps[0].toIntOrNull() ?: continue
                if (pIdx < 0) pIdx += totalPos else pIdx -= 1
                var nIdx = if (comps.size >= 3 && comps[2].isNotEmpty()) {
                  comps[2].toIntOrNull() ?: -1
                } else -1
                if (nIdx < 0 && comps.size >= 3 && comps[2].isNotEmpty()) {
                  nIdx += totalNorm
                } else if (nIdx > 0) {
                  nIdx -= 1
                } else {
                  nIdx = -1
                }
                if (pIdx in 0 until totalPos) {
                  faceVerts.add(pIdx to nIdx)
                }
              }
              if (faceVerts.size >= 3) {
                for (i in 1 until faceVerts.size - 1) {
                  appendTriangle(
                    rawPositions,
                    rawNormals,
                    faceVerts[0],
                    faceVerts[i],
                    faceVerts[i + 1],
                    triPos,
                    triNorm,
                  )
                }
              }
            }
          }
        }
      }
    }

    return normalizeAndBuild(triPos, triNorm, sourceName)
  }

  fun parseGlb(inputStream: InputStream, sourceName: String): Mesh3DData {
    val bytes = inputStream.readBytes()
    if (bytes.size < 20) error("Invalid GLB file")
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val magic = buf.int
    if (magic != 0x46546C67) error("Not a valid GLB binary header")
    buf.int // version
    buf.int // totalLength

    var jsonText: String? = null
    var binBytes: ByteArray? = null

    while (buf.remaining() >= 8) {
      val chunkLen = buf.int
      val chunkType = buf.int
      if (chunkLen < 0 || chunkLen > buf.remaining()) break
      val chunkData = ByteArray(chunkLen)
      buf.get(chunkData)
      when (chunkType) {
        0x4E4F534A -> jsonText = String(chunkData, Charsets.UTF_8)
        0x004E4942 -> binBytes = chunkData
      }
    }

    val json = JSONObject(jsonText ?: error("Missing GLB JSON chunk"))
    val bin = ByteBuffer.wrap(binBytes ?: error("Missing GLB BIN chunk")).order(ByteOrder.LITTLE_ENDIAN)

    val bufferViews = json.getJSONArray("bufferViews")
    val accessors = json.getJSONArray("accessors")
    val meshes = json.optJSONArray("meshes") ?: error("No meshes in GLB")

    val triPos = ArrayList<Float>(4096)
    val triNorm = ArrayList<Float>(4096)

    for (m in 0 until meshes.length()) {
      val primitives = meshes.getJSONObject(m).getJSONArray("primitives")
      for (p in 0 until primitives.length()) {
        val prim = primitives.getJSONObject(p)
        val attrs = prim.getJSONObject("attributes")
        if (!attrs.has("POSITION")) continue
        val posAccIdx = attrs.getInt("POSITION")
        val positions = readVec3Accessor(accessors, bufferViews, bin, posAccIdx)

        val normals = if (attrs.has("NORMAL")) {
          readVec3Accessor(accessors, bufferViews, bin, attrs.getInt("NORMAL"))
        } else {
          FloatArray(0)
        }

        val indices = if (prim.has("indices")) {
          readScalarIndices(accessors, bufferViews, bin, prim.getInt("indices"))
        } else {
          IntArray(positions.size / 3) { it }
        }

        val triCount = indices.size / 3
        for (t in 0 until triCount) {
          val i0 = indices[t * 3]
          val i1 = indices[t * 3 + 1]
          val i2 = indices[t * 3 + 2]
          if (i0 * 3 + 2 >= positions.size || i1 * 3 + 2 >= positions.size || i2 * 3 + 2 >= positions.size) continue
          val x0 = positions[i0 * 3]; val y0 = positions[i0 * 3 + 1]; val z0 = positions[i0 * 3 + 2]
          val x1 = positions[i1 * 3]; val y1 = positions[i1 * 3 + 1]; val z1 = positions[i1 * 3 + 2]
          val x2 = positions[i2 * 3]; val y2 = positions[i2 * 3 + 1]; val z2 = positions[i2 * 3 + 2]
          triPos.add(x0); triPos.add(y0); triPos.add(z0)
          triPos.add(x1); triPos.add(y1); triPos.add(z1)
          triPos.add(x2); triPos.add(y2); triPos.add(z2)

          if (normals.size >= positions.size) {
            triNorm.add(normals[i0 * 3]); triNorm.add(normals[i0 * 3 + 1]); triNorm.add(normals[i0 * 3 + 2])
            triNorm.add(normals[i1 * 3]); triNorm.add(normals[i1 * 3 + 1]); triNorm.add(normals[i1 * 3 + 2])
            triNorm.add(normals[i2 * 3]); triNorm.add(normals[i2 * 3 + 1]); triNorm.add(normals[i2 * 3 + 2])
          } else {
            val (nx, ny, nz) = faceNormal(x0, y0, z0, x1, y1, z1, x2, y2, z2)
            repeat(3) { triNorm.add(nx); triNorm.add(ny); triNorm.add(nz) }
          }
        }
      }
    }

    return normalizeAndBuild(triPos, triNorm, sourceName)
  }

  private fun readVec3Accessor(
    accessors: org.json.JSONArray,
    bufferViews: org.json.JSONArray,
    bin: ByteBuffer,
    accessorIndex: Int,
  ): FloatArray {
    val acc = accessors.getJSONObject(accessorIndex)
    val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
    val count = acc.getInt("count")
    val byteOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
    val byteStride = max(12, bv.optInt("byteStride", 12))
    val out = FloatArray(count * 3)
    for (i in 0 until count) {
      val off = byteOffset + i * byteStride
      if (off + 12 <= bin.capacity()) {
        out[i * 3] = bin.getFloat(off)
        out[i * 3 + 1] = bin.getFloat(off + 4)
        out[i * 3 + 2] = bin.getFloat(off + 8)
      }
    }
    return out
  }

  private fun readScalarIndices(
    accessors: org.json.JSONArray,
    bufferViews: org.json.JSONArray,
    bin: ByteBuffer,
    accessorIndex: Int,
  ): IntArray {
    val acc = accessors.getJSONObject(accessorIndex)
    val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
    val count = acc.getInt("count")
    val componentType = acc.getInt("componentType")
    val byteOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
    val out = IntArray(count)
    val stride = when (componentType) {
      5121 -> 1 // UNSIGNED_BYTE
      5123 -> 2 // UNSIGNED_SHORT
      5125 -> 4 // UNSIGNED_INT
      else -> 2
    }
    for (i in 0 until count) {
      val off = byteOffset + i * stride
      if (off + stride > bin.capacity()) break
      out[i] = when (componentType) {
        5121 -> bin.get(off).toInt() and 0xFF
        5123 -> bin.getShort(off).toInt() and 0xFFFF
        5125 -> bin.getInt(off)
        else -> bin.getShort(off).toInt() and 0xFFFF
      }
    }
    return out
  }

  private fun appendTriangle(
    rawPos: List<Float>,
    rawNorm: List<Float>,
    v0: Pair<Int, Int>,
    v1: Pair<Int, Int>,
    v2: Pair<Int, Int>,
    outPos: MutableList<Float>,
    outNorm: MutableList<Float>,
  ) {
    val p0 = v0.first * 3
    val p1 = v1.first * 3
    val p2 = v2.first * 3
    val x0 = rawPos[p0]; val y0 = rawPos[p0 + 1]; val z0 = rawPos[p0 + 2]
    val x1 = rawPos[p1]; val y1 = rawPos[p1 + 1]; val z1 = rawPos[p1 + 2]
    val x2 = rawPos[p2]; val y2 = rawPos[p2 + 1]; val z2 = rawPos[p2 + 2]

    outPos.add(x0); outPos.add(y0); outPos.add(z0)
    outPos.add(x1); outPos.add(y1); outPos.add(z1)
    outPos.add(x2); outPos.add(y2); outPos.add(z2)

    val hasNorm = v0.second >= 0 && v1.second >= 0 && v2.second >= 0 &&
      v0.second * 3 + 2 < rawNorm.size &&
      v1.second * 3 + 2 < rawNorm.size &&
      v2.second * 3 + 2 < rawNorm.size

    if (hasNorm) {
      val n0 = v0.second * 3
      val n1 = v1.second * 3
      val n2 = v2.second * 3
      outNorm.add(rawNorm[n0]); outNorm.add(rawNorm[n0 + 1]); outNorm.add(rawNorm[n0 + 2])
      outNorm.add(rawNorm[n1]); outNorm.add(rawNorm[n1 + 1]); outNorm.add(rawNorm[n1 + 2])
      outNorm.add(rawNorm[n2]); outNorm.add(rawNorm[n2 + 1]); outNorm.add(rawNorm[n2 + 2])
    } else {
      val (nx, ny, nz) = faceNormal(x0, y0, z0, x1, y1, z1, x2, y2, z2)
      repeat(3) {
        outNorm.add(nx)
        outNorm.add(ny)
        outNorm.add(nz)
      }
    }
  }

  private fun faceNormal(
    x0: Float, y0: Float, z0: Float,
    x1: Float, y1: Float, z1: Float,
    x2: Float, y2: Float, z2: Float,
  ): Triple<Float, Float, Float> {
    val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
    val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
    val nx = uy * vz - uz * vy
    val ny = uz * vx - ux * vz
    val nz = ux * vy - uy * vx
    val len = sqrt(nx * nx + ny * ny + nz * nz)
    return if (len > 1e-6f) Triple(nx / len, ny / len, nz / len) else Triple(0f, 1f, 0f)
  }

  private fun normalizeAndBuild(
    triPos: List<Float>,
    triNorm: List<Float>,
    sourceName: String,
  ): Mesh3DData {
    if (triPos.isEmpty()) {
      return Mesh3DData(FloatArray(0), FloatArray(0), 0, 0, sourceName)
    }
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
    var i = 0
    while (i < triPos.size) {
      val x = triPos[i]; val y = triPos[i + 1]; val z = triPos[i + 2]
      if (x < minX) minX = x; if (x > maxX) maxX = x
      if (y < minY) minY = y; if (y > maxY) maxY = y
      if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
      i += 3
    }
    val cx = (minX + maxX) * 0.5f
    val cy = (minY + maxY) * 0.5f
    val cz = (minZ + maxZ) * 0.5f
    val span = max(maxX - minX, max(maxY - minY, maxZ - minZ))
    val scale = if (span > 1e-5f) 2.2f / span else 1f

    val posArr = FloatArray(triPos.size)
    var k = 0
    while (k < triPos.size) {
      posArr[k] = (triPos[k] - cx) * scale
      posArr[k + 1] = (triPos[k + 1] - cy) * scale
      posArr[k + 2] = (triPos[k + 2] - cz) * scale
      k += 3
    }
    val normArr = triNorm.toFloatArray()
    val vertCount = posArr.size / 3
    return Mesh3DData(
      positions = posArr,
      normals = normArr,
      vertexCount = vertCount,
      triangleCount = vertCount / 3,
      sourceName = sourceName,
    )
  }
}
