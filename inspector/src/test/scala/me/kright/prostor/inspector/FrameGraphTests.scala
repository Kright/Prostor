package me.kright.prostor.inspector

import me.kright.prostor.vulkan.*

/** graphs of frames, without a window */
abstract class FrameGraphTests extends VulkanDeviceSuite {
  /** one frame, told as [[FrameGraph.recorder]] has it recorded */
  protected def recorded(frames: VulkanFrames)(record: VulkanCommandList => Unit)(using VulkanDevice): VulkanFrame = {
    // the uploads of a new device are not of the frame
    if (frames.history.length == 0) frames.frame(_ => ()).await()
    VulkanTestObserver.during(FrameGraph.recorder)(frames.frame(record).await())
    frames.await()
    frames.history.completed.nn
  }

  /** `Samples a after b, Reads c` */
  protected def told(uses: collection.IndexedSeq[FrameGraphUse]): String = uses.map(use => s"${use.use} ${use.state.name}").mkString(", ")

  protected def told(graph: FrameGraph): Seq[String] = graph.passes.map(pass => s"${pass.path}: ${told(pass.reads)} -> ${told(pass.writes)}").toSeq
}
