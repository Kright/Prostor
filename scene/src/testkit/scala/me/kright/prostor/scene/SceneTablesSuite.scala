package me.kright.prostor.scene

import me.kright.prostor.view.GlslDeviceSuite
import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.{GrowingBuffer, ObjectExtra, SceneTables}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuArray, GpuStruct, GpuTexture}

import java.lang.foreign.{Arena, MemorySegment, ValueLayout}
import scala.collection.immutable.ArraySeq
import scala.reflect.ClassTag

/** The tables of a scene and what lies in them on the GPU. */
trait SceneTablesSuite extends GlslDeviceSuite {
  protected given arena: Arena = Arena.ofAuto()

  /** each buffer grows at once */
  protected val small: SceneSizes = SceneSizes(vertices = 8, indexWords = 8, versions = 2, materials = 1, objects = 2)

  /** whether the GPU reads how many commands there are; where it does not, nothing goes by pieces */
  protected def hasCount(using VulkanDevice): Boolean = device.has(VulkanFeature.DrawIndirectCount)

  protected def withTables[T](body: SceneTables => T)(using VulkanDevice): T = {
    withScope(scope => body(scope(new SceneTables(glsl, small))))
  }

  protected def update(tables: SceneTables)(using VulkanDevice): Unit = device.queue.run("test/update")(tables.update(_))

  protected def bytesOf(part: VulkanCommandList => VulkanBufferPart)(using VulkanDevice): MemorySegment = withScope { scope =>
    var readback: VulkanReadback | Null = null
    device.queue.run("test/read") { list =>
      val from = part(list)
      val to = scope(new VulkanReadback("test/read", from.bytes))
      list.read(from, to)
      readback = to
    }
    MemorySegment.ofArray(readback.nn.await().toArray(ValueLayout.JAVA_BYTE))
  }

  protected inline def records[T](buffer: GrowingBuffer[VulkanBuffer[T]], first: Int, count: Int)(using GpuStruct[T], ClassTag[T], VulkanDevice): ArraySeq[T] = {
    val found = GpuArray[T](aligned(bytesOf(buffer.complete(_).slice(first, count))))
    ArraySeq.tabulate(count)(i => found(i))
  }

  protected def aligned(bytes: MemorySegment): MemorySegment = StreamMemory.copy(bytes)

  protected def imageOf(handle: GpuTexture)(using VulkanDevice): VulkanImage = {
    device.lifetimes.live.collectFirst { case image: VulkanImage if image.whole.texture == handle => image }.get
  }

  protected def requireSame(found: MemorySegment, expected: MemorySegment, what: String): Unit = {
    assert(found.byteSize == expected.byteSize && found.mismatch(expected) == -1, what)
  }

  /** every byte of its streams and each version */
  protected def requireInPool(geometry: GeometryPool, pooled: PooledMesh)(using VulkanDevice): Unit = {
    val mesh = pooled.mesh
    val vertices = mesh.positions.size
    val first = pooled.firstVertex
    requireSame(bytesOf(geometry.positions.complete(_).slice(first, vertices)), mesh.positions.memory, s"$mesh, positions")
    requireSame(bytesOf(geometry.surfaces.complete(_).slice(first, vertices)), mesh.surface.memory, s"$mesh, surface")
    val indexType = if (mesh.indices.wide) VulkanIndexType.UInt32 else VulkanIndexType.UInt16
    requireSame(bytesOf(geometry.indices.complete(_).slice(pooled.firstIndex, mesh.indices.size, indexType)), mesh.indices.memory, s"$mesh, indices")
    val colors = mesh.colors
    if (colors == null) assert(pooled.colorShift == ObjectExtra.noColors)
    else requireSame(bytesOf(geometry.indices.complete(_).slice(first + pooled.colorShift, vertices)), colors.memory, s"$mesh, colors")

    val versions = records(geometry.versions, pooled.firstVersion, mesh.lods.size + 1)
    assert(versions == mesh.lods.map { lod =>
      val share = if (lod.error == 0) 0f else (lod.error / mesh.sphere.r).toFloat
      LodVersion(share, pooled.firstIndex + lod.firstIndex, lod.indexCount, first)
    } :+ LodVersion.endOf(last = mesh.lods.size - 1, finest = 0), s"$mesh")
  }

  /** every texel */
  protected def requireTexture(handle: GpuTexture, texture: Texture, format: VulkanFormat)(using VulkanDevice): Unit = {
    val expected = texture.image match {
      case prepared: TexelImage => prepared
      case other => fail(s"${other.name} is not prepared")
    }
    val image = imageOf(handle)
    assert(image.info.format == format && image.info.width == expected.width && image.info.height == expected.height)
    val found = MemorySegment.ofArray(VulkanTestPictures.read(image.whole)).nn
    var from = 0L
    for (level <- expected.levels) {
      requireSame(found.asSlice(from, level.byteSize), level, s"$expected")
      from += level.byteSize
    }
    assert(from == found.byteSize)
  }
}
