package me.kright.prostor.light

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuSampler, GpuStruct, Pad}
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanCompare, VulkanDevice, VulkanFilter, VulkanSamplerInfo}

/** What the piece `shadow_filter` is given for all places of maps of a kind.
 *
 * @param kind      the number of a [[ShadowFilter]], or what a text of one's own makes of it
 * @param comparing one of `shadowSamplers`: linear, of images that repeat, for a map may be a torus
 * @param steps     nearer to the light by this, of the whole depth
 * @param texels    and by this, of the width of a texel
 * @param slope     and by this, of the depth that the triangle goes in a texel
 * @param plain     one of `samplers`: of images that repeat */
final case class ShadowSampling(kind: Int, comparing: GpuSampler, steps: Float, texels: Float, slope: Float, plain: GpuSampler, pad: Pad[8] = Pad()) derives GpuStruct


object ShadowSampling {
  /** where [[write]] puts that of common maps, and after it that of maps of precise boxes */
  private[light] inline val onSurface = 0
  private[light] inline val inAir = 2

  /** to be kept, not asked for every frame */
  def of(filter: ShadowFilter, bias: ShadowBias = ShadowBias())(using device: VulkanDevice): ShadowSampling = ShadowSampling(
    kind = filter.ordinal,
    comparing = device.samplers(VulkanSamplerInfo(VulkanFilter.Linear, compare = VulkanCompare.GreaterOrEqual)),
    steps = (1.5 / 65535 * bias.steps).toFloat,
    texels = (0.35 * bias.texels).toFloat,
    slope = (0.05 * bias.slope).toFloat,
    plain = device.samplers(VulkanSamplerInfo(VulkanFilter.Nearest)))

  /** @param boxes those of `withoutMap` if they are null; the penumbra of the sun is that in boxes too */
  private[light] def write(list: VulkanCommandList, common: ShadowSampling, boxes: PreciseBoxes | Null): GpuAddress[ShadowSampling] = {
    val ofBoxes = if (boxes == null) common else boxes.sampling
    list.write(4) { i =>
      val one = if (i == onSurface || i == inAir) common else ofBoxes
      // in the air the places of a cube make the mean of many, and four texels do for each
      val kind = if (i >= inAir) ShadowFilter.Hardware.ordinal else if (common.kind == ShadowFilter.Penumbra.ordinal) common.kind else one.kind
      ShadowSampling(kind, one.comparing, one.steps, one.texels, one.slope, one.plain)
    }
  }
}
