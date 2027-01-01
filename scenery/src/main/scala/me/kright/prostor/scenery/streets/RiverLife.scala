package me.kright.prostor.scenery.streets

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.model.WorldCell
import me.kright.prostor.nature.Wind
import me.kright.prostor.region.RegionHeights
import me.kright.prostor.scene.SceneNode
import me.kright.prostor.scenery.{CellDetail, GroundLayer, SceneryLife, ShownCell, ToldMaterials}
import me.kright.prostor.view.Viewpoint

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Waves that go with the wind, and houses and bridges seen in the water: the scene has one level mirror, which lies where the nearest water is. Where there is none it is left to others. */
final class RiverLife(app: ProstorApp, heights: RegionHeights) extends SceneryLife {
  val wind: Wind = new Wind(app, x = 2.2, z = 1.1)
  private val moving = new ToldMaterials(app, StreetMaterials.waterType)(_.copy(wind = wind.address, level = app.scene.mirrors.level.address, moves = 1))
  private val wetCells = mutable.HashSet.empty[WorldCell]
  /** the mirror lies where this one has put it */
  private var hasMirror = false

  override def arrived(cell: ShownCell, nodes: ArraySeq[SceneNode]): Unit = {
    moving.tell(nodes)
    if (cell.detail == CellDetail.Near && nodes.exists(_.parts.headOption.exists(_.model.model.root.name == GroundLayer.withWater))) wetCells += cell.cell
  }

  override def left(cell: ShownCell): Unit =
    if (cell.detail == CellDetail.Near) wetCells -= cell.cell

  override def follow(view: Viewpoint, dt: Double, hour: Double): Unit = {
    wind.follow()
    val eye = view.position
    val nearest = wetCells.minByOption(cell => Math.hypot(cell.middleX - eye.x, cell.middleZ - eye.z))
    val level = nearest.fold(Double.NaN)(cell => heights.water(Math.clamp(eye.x, cell.west, cell.east), Math.clamp(eye.z, cell.north, cell.south)))
    if (eye.y - level < RiverLife.highest) {
      app.scene.mirrors.level.height = level
      app.scene.mirrors.level.scale = 0.4
      hasMirror = true
    } else leaveMirror()
  }

  override def close(): Unit = leaveMirror()

  private def leaveMirror(): Unit = if (hasMirror) {
    app.scene.mirrors.level.height = Double.NaN
    hasMirror = false
  }
}


private[streets] object RiverLife {
  /** Metres over the water: from `fadesFrom` on what stands in it goes, at `highest` it is gone. */
  val fadesFrom = 130.0
  val highest = 250.0
}
