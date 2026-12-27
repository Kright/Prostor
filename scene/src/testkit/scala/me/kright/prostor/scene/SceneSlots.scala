package me.kright.prostor.scene

/** where the objects of a node are in the buffers of its scene */
object SceneSlots {
  /** of the first stand of the first part, the other stands follow */
  def firstOf(node: SceneNode): Int = node.parts(0).firstSlot
}
