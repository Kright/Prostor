package me.kright.prostor.scene


/** why an object shows the version it does */
enum VersionChoice derives CanEqual {
  /** the [[LodRule]] of the scene, by the distance */
  case Rule
  /** the same with the numbers of a node
   *
   * @param by the node of [[Scene.lod]] */
  case Detail(by: SceneNode)
  /** @param by the node of [[Scene.lod]], which has distances of its own */
  case Distances(by: SceneNode)
  /** @param by the node of [[Scene.fixVersion]] */
  case Fixed(by: SceneNode)
  /** the finest: a coarser one would sink into what it lies on */
  case Marking
}
