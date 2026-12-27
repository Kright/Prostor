package me.kright.prostor.scene

/** Whoever draws maps by a [[ShadowDraws]] and keeps them: told what has come of each, in the order they were asked for, once the GPU is
 * done. Of a list that was closed without a submit it is told nothing: who needs that watches the list, [[me.kright.prostor.vulkan.VulkanListWatcher]]. */
trait ShadowMapOwner {
  /** @param tag      as given with the map
   * @param commands it has needed: what to expect next time
   * @param isWhole  false if some of them had no room: the map lacks things and is to be drawn anew */
  def drawn(tag: Int, commands: Int, isWhole: Boolean): Unit

  /** which map it is, in words: for [[ShadowCuller.counts]], in the time of [[drawn]] */
  def nameOf(tag: Int): String = s"map $tag"
}
