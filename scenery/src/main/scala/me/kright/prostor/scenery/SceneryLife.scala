package me.kright.prostor.scenery

import me.kright.prostor.scene.SceneNode
import me.kright.prostor.view.Viewpoint

import scala.collection.immutable.ArraySeq

/** What of a layer changes from frame to frame: cars that drive, lamps at night, the wind. Of one region that is drawn in one app, called by the loop alone. */
trait SceneryLife extends AutoCloseable {
  /** A form of a cell stands in the scene from now on. Of the forms of a cell that stand one is shown and the others are hidden, and with them what hangs on their nodes.
   * A square of the land around the region is told too, as a far form; it may be wider than a cell.
   *
   * @param nodes one for each of the things with a place that the layer told of it, in their order; none where a model of the cell failed. Those of a far form have what all layers made, joined */
  def arrived(cell: ShownCell, nodes: ArraySeq[SceneNode]): Unit = ()

  /** it is about to go: what hung on its nodes goes with them */
  def left(cell: ShownCell): Unit = ()

  /** Once a frame.
   *
   * @param hour of the sun, 0 to 24 */
  def follow(view: Viewpoint, dt: Double, hour: Double): Unit

  override def close(): Unit = ()
}
