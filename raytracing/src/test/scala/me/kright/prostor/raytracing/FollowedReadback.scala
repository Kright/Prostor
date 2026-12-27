package me.kright.prostor.raytracing

import me.kright.prostor.scene.cull.ChosenVersion
import me.kright.prostor.vulkan.VulkanReadback
import me.kright.prostor.vulkan.struct.GpuArray

/** what rays have met, and the version of every object as displays show it with one sample */
final class FollowedReadback(ofMet: VulkanReadback, ofChosen: VulkanReadback, rays: Int, objects: Int) {
  def await(): (met: Seq[MetThing], shown: Seq[Int]) = {
    val (met, chosen) = (GpuArray[MetThing](ofMet.await()), GpuArray[ChosenVersion](ofChosen.await()))
    ((0 until rays).map(met(_)), (0 until objects).map { i =>
      val one = chosen(i)
      if (one.eighths >= 4) one.version + 1 else one.version
    })
  }
}
