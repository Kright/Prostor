package me.kright.prostor.scene.pipeline

import me.kright.prostor.scene.given
import me.kright.prostor.vulkan.VulkanTargetFormats

/** What is made once for each kind of picture; [[find]] waits for nobody. */
private[scene] final class ByFormats[T](make: VulkanTargetFormats => T) {
  /** replaced under the lock and never changed, for other threads read it */
  @volatile private var all = Array.empty[(formats: VulkanTargetFormats, made: T)]

  /** for a part of a second, on any thread */
  def prepare(formats: VulkanTargetFormats): T = synchronized {
    val known = find(formats)
    if (known != null) known.nn
    else {
      val made = make(formats)
      val one = (formats = formats, made = made)
      all = all :+ one
      made
    }
  }

  def find(formats: VulkanTargetFormats): T | Null = {
    val known = all
    var i = 0
    while (i < known.length) {
      if (known(i).formats == formats) return known(i).made
      i += 1
    }
    null
  }
}
