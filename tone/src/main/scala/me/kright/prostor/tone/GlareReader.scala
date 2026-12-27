package me.kright.prostor.tone

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.{EyeScreen, HdrPicture}
import me.kright.prostor.vulkan.struct.GpuAddress
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** What a shader is given of a glare, or of none. */
final class GlareReader(glare: Glare | Null)(using device: VulkanDevice) {
  private val linear = Glare.sampler(device)

  /** none for no glare */
  def screens: ArraySeq[EyeScreen] = if (glare != null && glare.strength > 0) glare.displays else ArraySeq.empty

  def write(list: VulkanCommandList, picture: HdrPicture): GpuAddress[GlareData] = {
    if (glare != null && glare.strength > 0) glare.write(list, picture)
    // every handle and address of a structure is to be good, whether it is read or not
    else list.write(GlareData(picture.resolved.whole.textureArray, linear, list.write(GlareReader.nowhere), count = 0, 0f, 0f, texel = 0f, strength = 0f, moved = 0f))
  }
}


private object GlareReader {
  private val nowhere = EyeScreen(Pga3dVector(), 0, Pga3dVector(), 0, Pga3dVector(), 0, Pga3dVector(), 0, Pga3dVector(), 0, Pga3dVector(), 0f)
}
