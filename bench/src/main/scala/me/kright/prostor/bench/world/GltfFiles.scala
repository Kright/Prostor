package me.kright.prostor.bench.world

import me.kright.prostor.importer.DdsBytes
import me.kright.prostor.model.*

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, StandardCopyOption}
import java.nio.{ByteBuffer, ByteOrder}
import java.security.MessageDigest
import java.util.{HexFormat, UUID}
import scala.collection.mutable

/** Writes models as an artist's tool would: a `.gltf`, its `.bin`, images in DDS, each once by its content however many models have it. Only what the world of
 * the bench has: opaque and cut-out materials, prepared images, the first versions of meshes. Any thread. */
final class GltfFiles(folder: Path) {
  Files.createDirectories(folder)

  def fileOf(name: String): Path = folder.resolve(s"$name.gltf")

  def write(name: String, model: Model): Unit = {
    val data = new ByteArrayOutputStream()
    val (views, accessors, meshes, materials, images, nodes) =
      (mutable.ArrayBuffer[String](), mutable.ArrayBuffer[String](), mutable.ArrayBuffer[String](), mutable.ArrayBuffer[String](), mutable.ArrayBuffer[String](), mutable.ArrayBuffer[String]())
    val (ofMaterials, ofImages) = (mutable.HashMap[Material, Int](), mutable.HashMap[Image, Int]())

    def accessor(count: Int, stride: Int, kind: String, component: Int, more: String = "")(put: (ByteBuffer, Int) => Unit): Int = {
      val bytes = ByteBuffer.allocate(count * stride).order(ByteOrder.LITTLE_ENDIAN)
      for (i <- 0 until count) put(bytes, i)
      while (data.size % 4 != 0) data.write(0)
      views += s"""{"buffer":0,"byteOffset":${data.size},"byteLength":${bytes.capacity}}"""
      data.write(bytes.array)
      accessors += s"""{"bufferView":${views.size - 1},"componentType":$component,"count":$count,"type":"$kind"$more}"""
      accessors.size - 1
    }

    def primitive(part: MeshPart): String = {
      val mesh = part.mesh
      val count = mesh.positions.size
      val (min, max) = (mesh.box.min, mesh.box.max)
      val places = accessor(count, 12, "VEC3", 5126, s""","min":[${min.x},${min.y},${min.z}],"max":[${max.x},${max.y},${max.z}]""") { (into, i) =>
        val p = mesh.positions(i)
        into.putFloat(p.x.toFloat).putFloat(p.y.toFloat).putFloat(p.z.toFloat)
      }
      val normals = accessor(count, 12, "VEC3", 5126) { (into, i) =>
        val n = mesh.surface.normal(i)
        into.putFloat(n.x.toFloat).putFloat(n.y.toFloat).putFloat(n.z.toFloat)
      }
      val uvs = accessor(count, 8, "VEC2", 5126)((into, i) => into.putFloat(mesh.surface.u(i).toFloat).putFloat(mesh.surface.v(i).toFloat))
      val lod = mesh.lods(0)
      val indices = if (count <= 65535) accessor(lod.indexCount, 2, "SCALAR", 5123)((into, i) => into.putShort(mesh.indices(lod.firstIndex + i).toShort))
      else accessor(lod.indexCount, 4, "SCALAR", 5125)((into, i) => into.putInt(mesh.indices(lod.firstIndex + i)))
      s"""{"attributes":{"POSITION":$places,"NORMAL":$normals,"TEXCOORD_0":$uvs},"indices":$indices,"material":${materialOf(part.material)}}"""
    }

    def imageOf(texture: Texture, uv: UvTransform): String = {
      val index = ofImages.getOrElseUpdate(texture.image, {
        images += s"""{"uri":"${store(texture.image.asInstanceOf[TexelImage])}"}"""
        images.size - 1
      })
      s"""{"index":$index,"extensions":{"KHR_texture_transform":{"scale":[${uv.scale.u},${uv.scale.v}]}}}"""
    }

    def materialOf(material: Material): Int = ofMaterials.getOrElseUpdate(material, {
      val uv = material.uv
      val color = material.baseColor
      val (colors, normals, surface) = (material.baseColorMap, material.normalMap, material.surfaceMap)
      val glow = material.emission
      val brightest = Math.max(1.0, Math.max(glow.r, Math.max(glow.g, glow.b)))
      materials += s"""{"name":"${material.name}","doubleSided":${material.doubleSided},"pbrMetallicRoughness":{"baseColorFactor":[${color.r},${color.g},${color.b},1],""" +
        s""""metallicFactor":${material.metallic},"roughnessFactor":${material.roughness}""" +
        (if (colors == null) "" else s""","baseColorTexture":${imageOf(colors, uv)}""") +
        (if (surface == null) "" else s""","metallicRoughnessTexture":${imageOf(surface, uv)}""") + "}" +
        (if (normals == null) "" else s""","normalTexture":${imageOf(normals, uv)}""") +
        (material.state match {
          case MaterialState.CutOut(threshold) => s""","alphaMode":"MASK","alphaCutoff":$threshold"""
          case _ => ""
        }) + s""","emissiveFactor":[${glow.r / brightest},${glow.g / brightest},${glow.b / brightest}],"extensions":{"KHR_materials_emissive_strength":{"emissiveStrength":$brightest}}}"""
      materials.size - 1
    })

    def nodeOf(node: Node): Int = {
      val children = node.children.map(nodeOf)
      val mesh = if (node.parts.isEmpty) "" else {
        meshes += s"""{"primitives":[${node.parts.map(primitive).mkString(",")}]}"""
        s""","mesh":${meshes.size - 1}"""
      }
      val (origin, scale) = (node.place.pose.origin, node.place.scale)
      val axes = Seq(node.place.pose.axisX, node.place.pose.axisY, node.place.pose.axisZ).map(axis => s"${axis.x * scale},${axis.y * scale},${axis.z * scale},0")
      nodes += s"""{"name":"${node.name}","matrix":[${axes.mkString(",")},${origin.x},${origin.y},${origin.z},1]$mesh${if (children.isEmpty) "" else s""","children":[${children.mkString(",")}]"""}}"""
      nodes.size - 1
    }

    val root = nodeOf(model.root)
    // each texture is of the image with its number
    val textures = images.indices.map(i => s"""{"extensions":{"MSFT_texture_dds":{"source":$i}}}""")

    def list(what: String, of: Iterable[String]): String = if (of.isEmpty) "" else s""","$what":[${of.mkString(",")}]"""

    replace(s"$name.bin", data.toByteArray)
    replace(s"$name.gltf", (s"""{"asset":{"version":"2.0"},"extensionsUsed":["MSFT_texture_dds","KHR_texture_transform","KHR_materials_emissive_strength"],"scene":0,"scenes":[{"nodes":[$root]}],""" +
      s""""buffers":[{"uri":"$name.bin","byteLength":${data.size}}]${list("bufferViews", views)}${list("accessors", accessors)}${list("meshes", meshes)}""" +
      s"""${list("materials", materials)}${list("images", images)}${list("textures", textures)}${list("nodes", nodes)}}""").getBytes(UTF_8))
  }

  /** @return the name of its file */
  private def store(image: TexelImage): String = {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(s"${image.width} ${image.height} ${image.format} ${image.srgb}".getBytes(UTF_8))
    image.levels.foreach(level => digest.update(level.asByteBuffer))
    val name = s"image-${HexFormat.of.formatHex(digest.digest).take(24)}.dds"
    if (!Files.exists(folder.resolve(name))) replace(name, DdsBytes.of(image, dxgi = image.format match {
      case TexelFormat.Bc7 => if (image.srgb) 99 else 98
      case TexelFormat.Bc5 => 83
      case other => throw new IllegalArgumentException(s"$image is of $other")
    }))
    name
  }

  /** nobody sees a half */
  private def replace(name: String, bytes: Array[Byte]): Unit = {
    val written = folder.resolve(s"$name.${UUID.randomUUID}.tmp")
    Files.write(written, bytes)
    Files.move(written, folder.resolve(name), StandardCopyOption.ATOMIC_MOVE)
  }
}
