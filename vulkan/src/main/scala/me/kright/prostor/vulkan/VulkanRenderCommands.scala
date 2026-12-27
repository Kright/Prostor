package me.kright.prostor.vulkan

import org.lwjgl.vulkan.VK10.*

/** What is recorded inside a pass. Draws keep their order where they overlap. */
final class VulkanRenderCommands private[vulkan](list: VulkanCommandList, rendering: VulkanRendering) extends VulkanBracketCommands(list, VK_PIPELINE_BIND_POINT_GRAPHICS) {
  /** null until [[indices]] */
  private var bound: VulkanIndexSlice | Null = null

  /** what this pass draws into, for a pipeline that is chosen by it */
  def targets: VulkanTargetFormats = list.declared.pass.nn.targets

  /** a pipeline made for the formats of this pass */
  def bind(pipeline: VulkanPipeline): Unit = {
    constants.bind(pipeline.program)
    val pass = list.declared.pass.nn
    if (!pipeline.isInto(pass.targets)) {
      throw new IllegalArgumentException(s"the pass \"${pass.label}\" draws into ${pass.targets}, and the pipeline of ${pipeline.program.label} " +
        s"is for ${pipeline.targets}")
    }
    vkCmdBindPipeline(vk, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline.handle)
  }

  /** Draws after it go into this rectangle of the picture and not past it, as if the pass were of it alone: many small pictures of one image
   * are drawn by one pass so, where a pass for each waits for the one before.
   *
   * @param x from the left of the image, inside the rectangle of the pass
   * @param y from its top */
  def within(x: Int, y: Int, width: Int, height: Int): Unit = {
    constants.requireInBracket("a rectangle")
    inlineRequire(rendering.contains(x, y, width, height)) {
      s"the pass \"${list.declared.pass.nn.label}\": the rectangle ${width}x$height at ($x, $y) is empty or not inside ${rendering.text}"
    }
    rendering.within(x, y, width, height)
  }

  /** the depth of the rectangle of [[within]], or of all the pass before it */
  def clearDepth(depth: Float): Unit = {
    constants.requireInBracket("a clear")
    val pass = list.declared.pass.nn
    inlineRequire(pass.depth != null)(s"the pass \"${pass.label}\" has no depth to clear")
    rendering.clearDepth(depth)
  }

  /** for the indexed draws after it */
  def indices(slice: VulkanIndexSlice): Unit = {
    constants.requireInBracket(slice.buffer.label)
    list.requireOpen(slice.buffer)
    vkCmdBindIndexBuffer(vk, slice.raw.handle, slice.firstByte, slice.indexType.vk)
    bound = slice
    if (list.isObserved) list.record.used(VulkanRowUse.Reads, slice.buffer)
  }

  /** three vertices a triangle; a shader finds them by `gl_VertexIndex` and `gl_InstanceIndex`, which count from the first ones */
  def draw(vertices: Int, instances: Int = 1, firstVertex: Int = 0, firstInstance: Int = 0): Unit = {
    constants.requirePushed()
    inlineRequire(vertices >= 0 && instances >= 0)(s"a draw of $vertices vertices, $instances instances")
    vkCmdDraw(vk, vertices, instances, firstVertex, firstInstance)
    list.record.drawn(triangles = vertices.toLong / 3 * instances)
  }

  /** @param first        among those of [[indices]]
   * @param vertexOffset is added to each index */
  def drawIndexed(count: Int, instances: Int = 1, first: Int = 0, vertexOffset: Int = 0, firstInstance: Int = 0): Unit = {
    val slice = requireIndices()
    inlineRequire(count >= 0 && instances >= 0 && first >= 0 && first.toLong + count <= slice.count) {
      s"a draw of $count indices from $first, $instances instances, out of ${slice.count} of ${slice.buffer.label}"
    }
    vkCmdDrawIndexed(vk, count, instances, first, vertexOffset, firstInstance)
    list.record.drawn(triangles = count.toLong / 3 * instances)
  }

  /** Commands a bracket or an upload has written, as many as `count` says. Where the device lacks [[VulkanFeature.DrawIndirectCount]] all of
   * `draws` are drawn, so [[VulkanCommandList.clearDraws]] goes before they are written.
   *
   * @param count one number; one greater than there are `draws` means all of them, and so does null */
  def drawIndirect(draws: VulkanSlice[DrawIndexed], count: VulkanSlice[Int] | Null = null): Unit = {
    if (count == null) drawIndirect(draws.buffer, draws.first, draws.count, counts = null, countAt = 0)
    else {
      inlineRequire(count.count == 1)(s"one count for ${draws.buffer.label}, and ${count.count} of ${count.buffer.label} are given")
      drawIndirect(draws.buffer, draws.first, draws.count, count.buffer, count.first)
    }
  }

  /** The same for loops of every frame: a slice that a method takes may be an allocation.
   *
   * @param first   of `most` commands
   * @param countAt where in `counts` their number is */
  def drawIndirect(draws: VulkanBuffer[DrawIndexed], first: Int, most: Int, counts: VulkanBuffer[Int] | Null, countAt: Int): Unit = {
    VulkanBufferPart.requireInside(draws.label, first, most, draws.count)
    if (counts != null) VulkanBufferPart.requireInside(counts.label, countAt, 1, counts.count)
    requireIndices()
    if (!list.device.has(VulkanFeature.DrawIndirectFirstInstance)) {
      throw new VulkanException(s"the list \"${list.label}\": ${list.device} has no `${VulkanFeature.DrawIndirectFirstInstance.vulkanName}`, " +
        "which `drawIndirect` needs: put it into VulkanNeeds.features, or draw directly")
    }
    list.requireOpen(draws)
    if (counts != null) list.requireOpen(counts)
    list.checks.requireDeclared("a list of draws", draws)
    if (counts != null) list.checks.requireDeclared("a count of draws", counts)
    list.device.indirectDraws.record(vk, draws, first, most, counts, countAt)
    list.record.drawn(triangles = VulkanRecord.unknown)
  }

  /** @param number of the question, each is asked once
   * @param draws  all of them together are asked about */
  inline def asking(passed: VulkanSamplesPassed, number: Int)(inline draws: Unit): Unit = {
    beginQuestion(passed, number)
    try draws finally vkCmdEndQuery(vk, passed.pool, number * passed.layers)
  }

  def beginQuestion(passed: VulkanSamplesPassed, number: Int): Unit = {
    constants.requireInBracket("a question")
    inlineRequire(number >= 0 && number < passed.count && passed.layers == targets.layers) {
      s"the question $number of ${passed.label}, ${passed.shape}, in the pass \"${list.declared.pass.nn.label}\" of ${targets.layers} layers"
    }
    list.requireOpen(passed)
    passed.requireAskedIn(list)
    vkCmdBeginQuery(vk, passed.pool, number * passed.layers, 0)
  }

  private def requireIndices(): VulkanIndexSlice = {
    constants.requirePushed()
    val slice = bound
    if (slice == null) throw new IllegalStateException(s"the list \"${list.label}\": an indexed draw before `indices`")
    slice
  }

  private[vulkan] override def begin(): Unit = {
    bound = null
    super.begin()
  }
}
