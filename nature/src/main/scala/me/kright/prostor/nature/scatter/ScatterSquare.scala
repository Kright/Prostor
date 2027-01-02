package me.kright.prostor.nature.scatter

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.Placement
import me.kright.prostor.nature.LandPoint
import me.kright.prostor.scene.{NodeLod, Scene, SceneModel, SceneNode}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** What one [[ScatterRing]] draws in a square of the world: counted by [[run]] beside the loop, then stood in the scene by it.
 *
 * @param cells along a side
 * @param size  the class of [[Thinning]] */
private[nature] final class ScatterSquare(layer: ScatterLayer, val column: Int, val row: Int, cells: Int, size: Int, modelCount: Int) extends Runnable {
  /** by model */
  private val places = new Array[FlatArray[Placement] | Null](modelCount)
  private val nodes = ArrayBuffer.empty[SceneNode]
  private var failure: Throwable | Null = null
  private var things = 0
  @volatile private var isCounted = false

  /** what went wrong in [[run]] is thrown here */
  def isMade: Boolean = isCounted && {
    if (failure != null) throw new IllegalStateException("a square of what is scattered", failure)
    true
  }

  /** of what [[isMade]] */
  def count: Int = things

  override def run(): Unit = {
    try gather() catch { case e: Throwable => failure = e }
    isCounted = true
  }

  private def gather(): Unit = {
    val found = Array.fill(places.length)(ArrayBuffer.empty[Placement])
    val point = new LandPoint
    for (i <- column * cells until (column + 1) * cells; k <- row * cells until (row + 1) * cells) {
      if (Thinning.classOf(layer.cells.scale(i, k)) == size) {
        val model = layer.modelAt(i, k, point)
        if (model >= 0) found(model) += Placement.at(layer.cells.x(i, k), point.height, layer.cells.z(i, k), layer.cells.yaw(i, k), layer.scaleAt(i, k, model, point))
      }
    }
    for (model <- found.indices if found(model).nonEmpty) {
      things += found(model).size
      places(model) = FlatArray.from(found(model).to(ArraySeq))
    }
  }

  def stand(scene: Scene, models: Array[SceneModel]): Unit = for (model <- places.indices) {
    val at = places(model)
    if (at != null) {
      val node = scene.add(models(model), at)
      if (layer.detail != 1) scene.lod(node, NodeLod(detail = layer.detail))
      nodes += node
    }
    places(model) = null
  }

  def leave(scene: Scene): Unit = {
    nodes.foreach(scene.remove)
    nodes.clear()
  }
}
