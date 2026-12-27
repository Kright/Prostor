package me.kright.prostor.scene.pipeline

import me.kright.prostor.scene.given
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** a pipeline that is known before a driver takes its time to make it */
private[scene] final class WantedPipeline(val program: WantedProgram, state: VulkanPipelineState, formats: VulkanTargetFormats) {
  @volatile private var ready: VulkanPipeline | Null = null

  /** on any thread; again does nothing */
  def make(): Unit = if (!isMade) ready = program.made.pipeline(state, formats)

  def isMade: Boolean = ready != null

  def made: VulkanPipeline = {
    val known = ready
    if (known == null) throw new IllegalStateException(s"a pipeline for $formats is drawn by and not made: `prepare` makes it before the first frame that needs it, that of a `SceneMirroring` too")
    known
  }
}


private[scene] object WantedPipeline {
  /** returns when all are there */
  def makeAll(wanted: ArraySeq[WantedPipeline], compiling: SideBySide): Unit = compiling.run(jobsOf(wanted))

  /** One for each program, for a driver takes its time for the first pipeline of a program. */
  def jobsOf(wanted: ArraySeq[WantedPipeline]): ArraySeq[() => Unit] = {
    val absent = wanted.filterNot(_.isMade)
    absent.map(_.program).distinct.map(program => () => absent.foreach(pipeline => if (pipeline.program eq program) pipeline.make()))
  }
}
