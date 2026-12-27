package me.kright.prostor.scene.gpu

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.SceneNode

/** Is told by [[NodeMoves.walk]] where nodes stand now. */
private[scene] trait NodeVisitor {
  /** The objects of each part of `node` from `first` on, `count` of them, stand in the world at the first `count` of `places`. The array
   * is used again after the call. */
  def placed(node: SceneNode, first: Int, count: Int, places: FlatArray[Placement]): Unit
}
