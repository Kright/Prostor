package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.gpu.NodeVisitor

import scala.collection.mutable

/** what a walk has told: the places of all objects by node, and how many times each was told */
final class NodesTold extends NodeVisitor {
  private val objects = mutable.HashMap[SceneNode, (places: FlatArray[Placement], times: Array[Int])]()

  override def placed(node: SceneNode, first: Int, count: Int, places: FlatArray[Placement]): Unit = {
    val told = objects.getOrElseUpdate(node, (places = FlatArray[Placement](node.objectCount), times = new Array[Int](node.objectCount)))
    for (i <- FastRange(count)) {
      told.places(first + i) = places(i)
      told.times(first + i) += 1
    }
  }

  def place(node: SceneNode, i: Int): Placement = objects(node).places(i)

  def times(node: SceneNode, i: Int): Int = objects.get(node).fold(0)(_.times(i))

  def clearTimes(): Unit = objects.values.foreach(told => java.util.Arrays.fill(told.times, 0))
}
