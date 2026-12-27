package me.kright.prostor.bench.world

import me.kright.prostor.view.Viewpoint

import scala.collection.immutable.ArraySeq

/** Who brings the tiles into the scene and takes them out: what is measured. On the thread of the loop. */
trait WorldHolder {
  /** once a frame, before it is drawn */
  def follow(viewpoint: Viewpoint): Unit

  /** whether something of it is drawn when it is looked at */
  def isThere(tile: WorldTile): Boolean

  /** nothing is on its way */
  def isSettled: Boolean

  /** what could not be loaded, a line each */
  def failures: ArraySeq[String]
}
