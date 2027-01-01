package me.kright.prostor.nature.ground

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{Mesh, Placement}
import me.kright.prostor.nature.GroundWindows
import me.kright.prostor.nature.ground.WindowReaches.{cells, patchOf}
import me.kright.prostor.scene.{Scene, SceneNode}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** Which squares of the land are drawn, and how large: a quadtree around the eye. The place of a patch among the `placements` follows from its square, so it stays there while it is drawn.
 *
 * @param cut for those over the border of a plot, null for a land without any */
private[nature] final class GroundPatches(scene: Scene, whole: SceneNode, cut: SceneNode | Null, windows: GroundWindows) {
  import GroundPatches.*

  private val columns, rows = new Array[Int](count)
  /** the frame in which a patch was last wanted, 0 while it is not there */
  private val seen = new Array[Int](count)
  /** which node has it, null while none does: inside of a plot */
  private val nodes = new Array[SceneNode | Null](count)
  private var frame = 0

  def follow(eyeX: Double, eyeZ: Double): Unit = {
    frame += 1
    val top = WindowLevel.count - 1
    val size = patchOf(top)
    val around = (windows.reach(top) / size).toInt + 1
    val column = Math.floor(eyeX / size).toInt
    val row = Math.floor(eyeZ / size).toInt
    var r = row - around
    while (r <= row + around) {
      var c = column - around
      while (c <= column + around) {
        if (isNear(top, c, r)) visit(top, c, r)
        c += 1
      }
      r += 1
    }
    hideOthers()
  }

  private def isNear(level: Int, column: Int, row: Int): Boolean = {
    val size = patchOf(level)
    windows.distance(column * size, row * size, size) < windows.reach(level)
  }

  private def visit(level: Int, column: Int, row: Int): Unit = {
    if (level > 0 && {
      val size = patchOf(level)
      windows.distance(column * size, row * size, size) < windows.reach(level - 1)
    }) {
      visit(level - 1, 2 * column, 2 * row)
      visit(level - 1, 2 * column + 1, 2 * row)
      visit(level - 1, 2 * column, 2 * row + 1)
      visit(level - 1, 2 * column + 1, 2 * row + 1)
    } else show(level, column, row)
  }

  private def show(level: Int, column: Int, row: Int): Unit = {
    val slot = (level * across + (row & (across - 1))) * across + (column & (across - 1))
    if (seen(slot) == 0 || columns(slot) != column || rows(slot) != row) {
      columns(slot) = column
      rows(slot) = row
      val node = nodeOf(level, column, row)
      if (nodes(slot) ne node) hide(slot)
      nodes(slot) = node
      if (node != null) scene.move(node, slot, placeOf(level, column, row))
    }
    seen(slot) = frame
  }

  private def hideOthers(): Unit = {
    var slot = 0
    while (slot < count) {
      if (seen(slot) != 0 && seen(slot) != frame) {
        seen(slot) = 0
        hide(slot)
      }
      slot += 1
    }
  }

  private def hide(slot: Int): Unit = {
    val node = nodes(slot)
    if (node != null) scene.move(node, slot, hidden)
    nodes(slot) = null
  }

  private def nodeOf(level: Int, column: Int, row: Int): SceneNode | Null = if (cut == null) whole else {
    val size = patchOf(level)
    val around = Math.sqrt(0.5) * size
    // the ground ends before the plot, by twice as much where its cells slide
    val before = 2 * PlotRim.gap * WindowLevel.texelOf(level)
    val far = windows.land.fromPlot((column + 0.5) * size, (row + 0.5) * size, within = around + before)
    if (far > around + before) whole else if (far < -around) null else cut
  }

  private def placeOf(level: Int, column: Int, row: Int): Placement = {
    val size = patchOf(level)
    // two texels a cell
    var least = Float.PositiveInfinity
    var most = Float.NegativeInfinity
    var i = 0
    while (i < 9) {
      val height = windows.heightOf(level, cells * (2 * column + i % 3), cells * (2 * row + i / 3))
      least = Math.min(least, height)
      most = Math.max(most, height)
      i += 1
    }
    Placement.at(column * size, 0.5 * (least + most), row * size, scale = size / cells)
  }
}


private[nature] object GroundPatches {
  /** patches of one level in a row, with their number by the last bits of their column: more than are drawn at once */
  private inline val across = 16
  private inline val count = WindowLevel.count * across * across
  private val hidden = Placement.at(0, -20_000, 0, scale = 1e-5)

  /** of a new ground */
  def placements: FlatArray[Placement] = FlatArray.from(ArraySeq.fill(count)(hidden))

  /** Cells of a metre. Its heights are nothing but the sphere by which a patch is left out: room for a slope of 56 degrees from side to side. */
  def mesh(using Arena): Mesh = {
    val side = cells + 1
    val places = FlatArray.from(ArraySeq.tabulate(side * side)(i => Pga3dPoint(i % side, if (i % 2 == 0) -12 else 12, i / side)))
    val normals = FlatArray.from(ArraySeq.fill(side * side)(Pga3dVector(0, 1, 0)))
    val triangles = Array.tabulate(cells * cells) { i =>
      val corner = i / cells * side + i % cells
      Array(corner, corner + side, corner + side + 1, corner, corner + side + 1, corner + 1)
    }.flatten
    Mesh.ofVersions("patch", Mesh("patch", places, triangles, normals = normals) -> 0.0)
  }
}
