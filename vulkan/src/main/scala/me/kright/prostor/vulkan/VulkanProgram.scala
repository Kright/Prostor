package me.kright.prostor.vulkan

import me.kright.gametools.util.closeOnFailure
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** Compiled stages: a compute one alone, or a vertex one, with a fragment one or without it. A stage that breaks the rules of
 * [[VulkanTable]] and of addresses is refused here; the type of its push constants is checked at the first push. */
final class VulkanProgram(label: String, firstStages: ArraySeq[VulkanSpirv])(using VulkanDevice) extends VulkanResource(label) {
  @volatile private var parts = scope.addOrCloseScope(new VulkanProgramParts(label, firstStages))

  /** changed under a lock of its own: a push does not wait for a pipeline another thread makes */
  @volatile private var knownPipelines = Array.empty[VulkanPipeline]
  private val makingPipeline = new Object
  made()

  /** those of the last [[become]], if there was one */
  def stages: ArraySeq[VulkanSpirv] = parts.stages

  def isCompute: Boolean = parts.isCompute

  /** False for a program that reads no push constants. What is pushed for it is not looked at: a shader that takes the place of another may need
   * less than that. */
  def takesPush: Boolean = parts.takesPush

  /** `VkShaderModule`, one for each of [[stages]] */
  def modules: ArraySeq[Long] = parts.modules

  /** 0 for a program that draws */
  def computePipeline: Long = parts.computePipeline

  /** waits for the pipeline another thread makes now, which is freed with the others */
  override def close(): Unit = makingPipeline.synchronized(super.close())

  override def allocatedBytes: Long = 0L

  override def shape: String = s"a program of ${stages.map(_.name).mkString(" and ")}"

  /** The same object for equal arguments. The first call for them makes the pipeline, which may take many milliseconds: on any thread before the
   * first frame, not inside one. */
  def pipeline(state: VulkanPipelineState, targets: VulkanTargetFormats): VulkanPipeline = {
    val known = findPipeline(state, targets)
    if (known != null) known else makingPipeline.synchronized {
      val madeMeanwhile = findPipeline(state, targets)
      if (madeMeanwhile != null) madeMeanwhile else makePipeline(state, targets)
    }
  }

  def pipeline(state: VulkanPipelineState, pass: VulkanRenderPass): VulkanPipeline = pipeline(state, pass.targets)

  /** Those made by now, a copy. More of them while frames are drawn: a frame has waited. */
  def pipelines: ArraySeq[VulkanPipeline] = knownPipelines.to(ArraySeq)

  /** A program of other stages of the same kinds with all that this one has by now: its pipelines are made, the types that were pushed fit. It takes
   * as long as loading them did, on any thread, while this one goes on drawing; then [[become]]. */
  def remade(stages: ArraySeq[VulkanSpirv]): VulkanProgram = {
    val next = new VulkanProgram(label, stages)
    next.closeOnFailure(prepare(next))
    next
  }

  /** makes in `next` what this one has got since [[remade]] */
  def prepare(next: VulkanProgram): Unit = {
    require(next.stages.map(_.stage) == stages.map(_.stage), s"$label is $shape, and is to become ${next.shape}")
    parts.pushTypes.foreach(known => next.pushTypeOf(known.struct))
    knownPipelines.foreach(known => next.pipeline(known.state, known.targets))
  }

  /** Takes the stages and the pipelines of `next`, which is closed: what is bound from here on is of them, also by a [[VulkanPipeline]] that somebody
   * keeps. Lists that have bound the ones before go on with those. Between two frames, on the thread that records them. */
  def become(next: VulkanProgram): Unit = {
    makingPipeline.synchronized {
      if (!isClosed) {
        prepare(next)
        for (known <- knownPipelines) known.follow(next.pipeline(known.state, known.targets))
        val before = parts
        next.scope.detach(next.parts)
        parts = scope(next.parts)
        scope.detach(before)
        device.lifetimes.closeLater(before)
      }
    }
    next.close()
  }

  /** throws if the program does not write these colours of a pass */
  private[vulkan] def requireColors(formats: ArraySeq[VulkanFormat], blend: VulkanBlend): Unit = parts.reflections.last.requireColors(formats, blend)

  /** Compares names, kinds and offsets at the first call for `struct`, a reference after; throws at a difference. */
  private[vulkan] def pushTypeOf(struct: GpuStruct[?]): VulkanPushType = {
    val of = parts
    val known = of.pushTypes
    var i = 0
    while (i < known.length) {
      if (known(i).struct eq struct) return known(i)
      i += 1
    }
    addPushType(of, struct)
  }

  private def findPipeline(state: VulkanPipelineState, targets: VulkanTargetFormats): VulkanPipeline | Null = {
    val known = knownPipelines
    var i = 0
    while (i < known.length) {
      if (known(i).isFor(state, targets)) return known(i)
      i += 1
    }
    null
  }

  private def makePipeline(state: VulkanPipelineState, targets: VulkanTargetFormats): VulkanPipeline = {
    if (isClosed) throw new IllegalStateException(s"a pipeline of $label, which is closed")
    val begun = System.nanoTime()
    val handle = new VulkanPipelineBuilder(this, state, targets).make()
    val made = new VulkanPipeline(this, state, targets, handle, firstMadeInNs = System.nanoTime() - begun)
    parts.ownPipeline(handle)
    knownPipelines = knownPipelines :+ made
    made
  }

  private def addPushType(of: VulkanProgramParts, struct: GpuStruct[?]): VulkanPushType = {
    of.reflections.foreach(_.requirePushOf(struct))
    val added = new VulkanPushType(struct)
    of.synchronized {
      of.pushTypes = of.pushTypes :+ added
    }
    added
  }
}
