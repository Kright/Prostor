package me.kright.prostor.vulkan

/** The suite it is mixed into once more, where the GPU cannot read how many commands there are. A card that never can is there already. */
trait WithoutDrawCount extends VulkanDeviceSuite {
  override protected def needs: VulkanNeeds = VulkanNeeds(without = Set(VulkanFeature.DrawIndirectCount))

  override protected def whyCancelled(card: VulkanPhysicalDevice): String | Null = {
    if (card.features.contains(VulkanFeature.DrawIndirectCount)) super.whyCancelled(card) else s"$card never reads a count: these tests ran so already"
  }
}
