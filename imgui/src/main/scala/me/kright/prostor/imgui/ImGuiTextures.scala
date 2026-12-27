package me.kright.prostor.imgui

import imgui.ImDrawData
import me.kright.prostor.vulkan.*

import java.lang.foreign.{MemorySegment, ValueLayout}
import scala.collection.mutable

/** The textures ImGui asks for, its letters: it draws those it needs and tells by `ImTextureData` what to make of them. The binding does not
 * have that structure, so it is read here, from the memory of ImGui. */
private[imgui] final class ImGuiTextures(label: String)(using device: VulkanDevice) extends AutoCloseable {
  import ImGuiTextures.{DrawData, Status, TextureData, Vector, memory}

  /** by the address of `ImTextureData` */
  private val images = mutable.LongMap[VulkanImage]()

  /** after `ImGui.render()` */
  def update(data: ImDrawData): Unit = {
    val all = memory.get(ValueLayout.JAVA_LONG, data.ptr + DrawData.textures)
    val first = memory.get(ValueLayout.JAVA_LONG, all + Vector.data)
    var i = 0
    while (i < memory.get(ValueLayout.JAVA_INT, all + Vector.size)) {
      update(memory.get(ValueLayout.JAVA_LONG, first + i * 8L))
      i += 1
    }
  }

  override def close(): Unit = {
    images.values.foreach(_.close())
    images.clear()
  }

  private def update(texture: Long): Unit = int(texture, TextureData.status) match {
    case Status.wantCreate =>
      val info = VulkanImageInfo(s"$label/letters ${int(texture, TextureData.uniqueId)}", VulkanFormat.Rgba8,
        width = int(texture, TextureData.width), height = int(texture, TextureData.height))
      val image = new VulkanImage(info)
      images(texture) = image
      upload(texture, image)
      done(texture, Status.ok, id = ImGuiTexture.of(image.whole))
    case Status.wantUpdates =>
      // all of it, though ImGui names the rectangles: an upload is of a whole mip, and new letters are rare
      val image = images(texture)
      upload(texture, image)
      done(texture, Status.ok, id = ImGuiTexture.of(image.whole))
    case Status.wantDestroy =>
      images.remove(texture).foreach(_.close())
      done(texture, Status.destroyed, id = ImGuiTexture.none)
    case _ =>
  }

  private def upload(texture: Long, to: VulkanImage): Unit = {
    val pixels = memory.get(ValueLayout.JAVA_LONG, texture + TextureData.pixels)
    device.uploads.writeImage(to)(MemorySegment.copy(memory, pixels, _, 0L, to.levelBytes(0)))
  }

  private def done(texture: Long, status: Int, id: Long): Unit = {
    memory.set(ValueLayout.JAVA_LONG, texture + TextureData.id, id)
    memory.set(ValueLayout.JAVA_INT, texture + TextureData.status, status)
  }

  private def int(texture: Long, offset: Long): Int = memory.get(ValueLayout.JAVA_INT, texture + offset)
}


/** Offsets in the structures of `imgui.h` 1.92.7 on 64 bits; [[ImGuiLibrary]] refuses another version. */
private object ImGuiTextures {
  /** all there is, by address */
  private val memory = MemorySegment.NULL.reinterpret(Long.MaxValue)

  private object DrawData {
    inline val textures = 64L
  }

  private object Vector {
    inline val size = 0L
    inline val data = 8L
  }

  private object TextureData {
    inline val uniqueId = 0L
    inline val status = 4L
    inline val id = 16L
    inline val width = 28L
    inline val height = 32L
    inline val pixels = 40L
  }

  private object Status {
    inline val ok = 0
    inline val destroyed = 1
    inline val wantCreate = 2
    inline val wantUpdates = 3
    inline val wantDestroy = 4
  }
}
