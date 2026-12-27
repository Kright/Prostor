package me.kright.prostor.vulkan

/** A device drawn on in each way it may take indirect draws: by the count, all at once, a call for each. */
object VulkanIndirectWays {
  private val lacking = Seq[Set[VulkanFeature]](
    Set.empty, Set(VulkanFeature.DrawIndirectCount), Set(VulkanFeature.DrawIndirectCount, VulkanFeature.MultiDrawIndirect))

  /** what `body` gives on a device of its own for each way */
  def each[T](card: VulkanPhysicalDevice)(body: VulkanDevice ?=> T): Seq[T] = lacking.map { without =>
    val device = new VulkanDevice(card.instance, VulkanNeeds(without = without), card)
    try body(using device) finally device.close()
  }
}
