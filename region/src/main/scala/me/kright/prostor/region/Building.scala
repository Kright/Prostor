package me.kright.prostor.region

import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.site.Chance


/** A house, or a part of one with a height and a roof of its own: then the whole of it is not told, but by [[whole]].
 *
 * @param id           a number that no other has: what is drawn by lot follows from it, so it is always the same
 * @param whole        its id if it is no part
 * @param foot         where the ground is 0 for all heights here: the middle of the whole
 * @param height       of its highest point, metres
 * @param levels       of windows under the roof, from `minHeight` up; 0 for a part that is only a roof and for a monument
 * @param minHeight    of its lowest: a part over a passage hangs in the air
 * @param roofHeight   of the roof alone, 0 for a flat one: the walls end at `height - roofHeight`
 * @param roofFall     a unit vector to where a slope goes down; a ridge lies across it
 * @param colour       of the walls, null for one that suits the house, as `roofColour`
 * @param roofMaterial and `material`, that of the walls, null for what is usual there
 * @param role         null for one that shows nothing beside its kind
 * @param yearBuilt    0 if it is not known
 * @param name         a house that has one is never drawn as a row of houses
 * @param isRoofGuessed nobody told `roof`: it gives way where a row of houses looks better with another
 * @param isFallGuessed the same of `roofFall`
 * @param isRoofMaterialGuessed the same of `roofMaterial`
 * @param tags         whatever else its source tells, for a program: nothing here reads them */
final case class Building(id: Long, whole: Long, shape: GroundShape, foot: GroundPoint, kind: BuildingKind, height: Double, levels: Int, minHeight: Double = 0,
                          roof: RoofShape = RoofShape.Flat, roofHeight: Double = 0, roofFall: GroundPoint = GroundPoint(0, 1), colour: LinearColor | Null = null, roofColour: LinearColor | Null = null,
                          roofMaterial: RoofMaterial | Null = null, material: WallMaterial | Null = null, role: BuildingRole | Null = null, yearBuilt: Int = 0, name: String = "",
                          isRoofGuessed: Boolean = false, isFallGuessed: Boolean = false, isRoofMaterialGuessed: Boolean = false, tags: Map[String, String] = Map.empty) {
  /** where the walls end and the roof begins */
  def eaves: Double = height - roofHeight
}


object Building {
  given CanEqual[Building | Null, Building | Null] = CanEqual.derived

  /** A house of which one tells what one knows; the rest is what is usual in its land, always the same for the same house.
   * What is not asked here, colours or a name, one sets by `copy`; a part of a larger house gets its `whole` and its `foot` so too.
   *
   * @param shape     [[GroundShape.of]] makes it of corners
   * @param height    of the highest point, metres over the foot; NaN for that of the levels with the roof
   * @param levels    from the ground up, those under `minHeight` too; NaN by the height, else by the custom of the land. 0 for a part that is only a roof
   * @param roof      null for the usual one, as `roofFall`
   * @param roofHeight of the roof alone; NaN for a usual slope
   * @param minHeight NaN for the ground, and for a canopy just under its roof
   * @param foot      null for the middle of the shape
   * @param id        less than 0 for one that is made of its corners: then it stays while the house does not move
   * @param usualWalls metres to the eaves where neither height nor levels tell them; NaN for the custom
   * @param usualRoof by metres to the eaves, for a roof that is not told; null for the custom of a house alone */
  def of(shape: GroundShape, height: Double = Double.NaN, levels: Double = Double.NaN, kind: BuildingKind = BuildingKind.House, roof: RoofShape | Null = null, roofHeight: Double = Double.NaN, roofFall: GroundPoint | Null = null,
         minHeight: Double = Double.NaN, foot: GroundPoint | Null = null, id: Long = -1, custom: RoofCustom = RoofCustom.usual, usualWalls: Double = Double.NaN, usualRoof: (Double => UsualRoof) | Null = null): Building = {
    val number = if (id < 0) RegionId.of(shape.outline) else id
    val chance = Chance.of(number)
    val bottom = Math.max(0, if (!minHeight.isNaN) minHeight else if (kind == BuildingKind.Canopy) (if (height.isNaN) kind.levelHeight else height) - 0.4 else 0.0)
    val walls = {
      if (levels > 0) kind.wallsOf(levels) else if (!height.isNaN) height
      else Math.max(if (usualWalls.isNaN) custom.walls(kind, shape.area) * (0.95 + 0.1 * chance) else usualWalls, bottom + kind.levelHeight)
    }
    val usual = if (usualRoof == null) custom.roof(kind, shape.area, walls, shape) else usualRoof(walls)
    val shapeOfRoof = if (roof != null) roof else if (kind == BuildingKind.Church && bottom > 0) RoofShape.Flat else usual.shape
    val fall = if (roofFall == null) usualFall(shape) else roofFall
    val rise = if (shapeOfRoof == RoofShape.Flat) 0.0 else if (roofHeight.isNaN) usual.rise(shapeOfRoof, kind, across(shape, fall), chance) else roofHeight
    val top = if (!height.isNaN && height > bottom) height else (if (walls > bottom) walls else bottom + kind.levelHeight) + rise
    // under the roof is a wall of a man's height at least, but for a part that is a roof and no more
    val room = top - bottom
    val ofRoof = if (levels == 0) (if (rise > 0) Math.min(rise, room) else 0.0) else Math.min(rise, Math.max(room - 2.2, room * 0.5))
    val seen = if (levels == 0 || kind == BuildingKind.Monument) 0 else Math.max(1, Math.round(if (levels > 0) levels - bottom / kind.levelHeight else (room - ofRoof) / kind.levelHeight).toInt)
    Building(number, number, shape, if (foot == null) shape.middle else foot, kind, top, seen, Math.min(bottom, top - 0.2), shapeOfRoof, ofRoof, fall,
      roofMaterial = custom.material(shapeOfRoof, kind, usual), isRoofGuessed = roof == null, isFallGuessed = roofFall == null, isRoofMaterialGuessed = true)
  }

  /** @param isAlong whether it falls along the house, so that the ridge lies across it; most ridges lie along */
  def usualFall(shape: GroundShape, isAlong: Boolean = false): GroundPoint = {
    val ridge = if (isAlong) shape.sides.short else shape.sides.long
    ridge.right * (1 / Math.max(ridge.length, 1e-3))
  }

  /** metres from eaves to eaves, the way a roof falls; of a house around courts those of a wing */
  def across(shape: GroundShape, fall: GroundPoint): Double = {
    val (long, short) = shape.sides
    val wide = if (Math.abs(fall.x * long.x + fall.z * long.z) < 0.7 * long.length) short.length else long.length
    if (shape.holes.isEmpty && shape.area < 1500) wide else Math.min(wide, shape.wing)
  }
}
