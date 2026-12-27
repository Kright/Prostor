package me.kright.prostor.editor

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.scenefile.LayoutShape
import me.kright.prostor.model.SolidShape

import scala.collection.immutable.ArraySeq

/** The shapes that Shift+A offers first, as Blender does under "Mesh": of a metre each, so that S X 12 makes twelve of it, and with the grid that shows them. */
private[editor] object ShapeShelf {
  /** @param kind of a new name
   *  @param take gets it with the shape */
  def choices(take: (kind: String, shape: LayoutShape) => Unit): ArraySeq[MenuChoice] = {
    def choice(name: String, otherNames: String, kind: SolidShape, size: Pga3dVector = Pga3dVector(1, 1, 1)): MenuChoice =
      MenuChoice(name, s"${lengthOf(size.x)} × ${lengthOf(size.y)} × ${lengthOf(size.z)} m", heading = "Mesh", otherNames)(take(name, LayoutShape(kind, size, hasGrid = true)))

    ArraySeq(
      choice("box", "cube wall post", SolidShape.Box),
      choice("plane", "floor plate slab ground", SolidShape.Box, Pga3dVector(10, 0.1, 10)),
      choice("ramp", "wedge slope roof", SolidShape.Ramp),
      choice("cylinder", "column pole tank", SolidShape.Cylinder),
      choice("cone", "roof tree", SolidShape.Cone),
      choice("ball", "uv sphere dome bush", SolidShape.Ball))
  }

  private def lengthOf(metres: Double): String = if (metres == Math.rint(metres)) metres.toInt.toString else metres.toString
}
