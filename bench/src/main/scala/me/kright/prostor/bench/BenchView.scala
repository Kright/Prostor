package me.kright.prostor.bench

import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.VulkanCommandList

/** what a scene gives for a frame
 *
 * @param passes of its own, over what is opaque */
final class BenchView(val viewpoint: Viewpoint, val passes: VulkanCommandList => Unit = _ => ())
