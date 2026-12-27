package me.kright.prostor.sky

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*

/** The small tables between two [[CloudKey]]s, for the frame: every surface reads them, so they are mixed once. */
private[sky] final class CloudMix(programs: CloudPrograms, detail: CloudsDetail)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val mirrored: VulkanImage = table("mirrored", SkyNumbers.mirrored, layers = EyeTables.roughnesses.length)
  val seen: VulkanImage = table("seen", SkyNumbers.seen, layers = 1)
  val illuminance: VulkanImage = table("illuminance", SkyNumbers.illuminance)
  val air: VulkanImage = table("air", SkyNumbers.cloudAir)
  val shadow: VulkanImage = table("shadow", TableSize(detail.side / 2, detail.side / 2), format = VulkanFormat.Rg8)
  private val linear = device.samplers(VulkanSamplerInfo(VulkanFilter.Linear, VulkanWrap.ClampToEdge, VulkanWrap.ClampToEdge))
  private val mirroredLayers = Array.tabulate(mirrored.arrayLayers)(i => mirrored.view(layers = i to i))
  private val seenTarget = seen.view(layers = 0 to 0)

  /** @param scale of the sky of this frame */
  def fill(list: VulkanCommandList, first: CloudKey, second: CloudKey, share: Double, scale: Float): Unit = {
    list.writes(mirrored.whole).writes(seen.whole).writes(illuminance.whole).writes(air.whole).writes(shadow.whole).compute("clouds/mixed") { compute =>
      compute.bind(programs.mix)
      def go(from: GpuTexture, to: GpuTexture, target: VulkanImageView, firstScale: Float, secondScale: Float): Unit = {
        compute.push(CloudMixPush(from, to, target.storage, linear, firstScale, secondScale, share.toFloat))
        SkyPrograms.dispatch(compute, target.width, target.height)
      }

      var i = 0
      while (i < mirroredLayers.length) {
        go(first.mirroredLayers(i), second.mirroredLayers(i), mirroredLayers(i), scale / first.tableScale, scale / second.tableScale)
        i += 1
      }
      go(first.seenTexture, second.seenTexture, seenTarget, scale / first.tableScale, scale / second.tableScale)
      go(first.illuminance.whole.texture, second.illuminance.whole.texture, illuminance.whole, scale / first.tableScale, scale / second.tableScale)
      go(first.air.whole.texture, second.air.whole.texture, air.whole, scale / first.scale, scale / second.scale)
      go(first.penumbra.whole.texture, second.penumbra.whole.texture, shadow.whole, 1, 1)
    }
  }

  override def close(): Unit = scope.close()

  private def table(name: String, size: TableSize, layers: Int = 0, format: VulkanFormat = VulkanFormat.Rgba16Float): VulkanImage = {
    scope.addOrCloseScope(SkyPrograms.table(s"clouds/mixed/$name", size, layers, format))
  }
}
