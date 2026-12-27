package me.kright.prostor.light.shadow

import me.kright.prostor.scene.ShadowDraws

/** The map of one light for a [[PreciseBox]], in a tile of [[BoxTiles]]. */
private[light] abstract class BoxMap {
  /** that it is to have, texels; 0 for none */
  var side = 0
  /** commands that it has needed */
  var expected: Int = ShadowDraws.unknownCommands

  /** that it has, 0 for none */
  def tileSide: Int

  /** it is to be drawn anew */
  def forget(): Unit

  def take(tile: ShadowTile): Unit

  /** @return what it had */
  def give(): ShadowTile

  final def tell(commands: Int, isWhole: Boolean): Unit = {
    expected = Math.max(expected, commands)
    if (!isWhole) forget()
  }
}
