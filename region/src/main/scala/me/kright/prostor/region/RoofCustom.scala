package me.kright.prostor.region

import scala.collection.immutable.ArraySeq

/** How a land roofs its houses, and how high they are: for those of which nothing is known.
 *
 * @param alone  a house with ground around it
 * @param inRows wall to wall with others, as in an old town
 * @param flats  a block of flats that stands alone, five storeys and more; one over 24 m or 1500 m² is flat anywhere, but for an old one around its courts
 * @param houseLevels storeys of a house, where hardly any house of a place is known
 * @param flatLevels  the same of what is larger: pairs of cottages in one land, blocks of flats in another */
final case class RoofCustom(alone: UsualRoof, inRows: UsualRoof, flats: UsualRoof = UsualRoof.flat(), houseLevels: Int = 2, flatLevels: Int = 5) derives CanEqual {
  /** metres to the eaves of a house of which nothing is told, m² its area */
  def walls(kind: BuildingKind, area: Double): Double = kind.wallsOf(kind match {
    case BuildingKind.House => houseLevels
    case BuildingKind.Apartments => flatLevels
    // a wide tower is a bastion
    case BuildingKind.Tower if area > 250 => 3
    case _ => kind.usualLevels
  })

  /** Of a house of which nothing is told.
   *
   * @param area      m² under the roof
   * @param walls     metres to the eaves
   * @param whole     the outline of all of it, where the roof is that of a part
   * @param isInRow   whether it stands wall to wall with another; asked only where it matters
   * @param flatShare of flat roofs among the houses around, which goes before the custom; NaN if it is not known */
  def roof(kind: BuildingKind, area: Double, walls: Double, whole: GroundShape, isInRow: => Boolean = false, flatShare: => Double = Double.NaN): UsualRoof = kind match {
    case BuildingKind.House | BuildingKind.Apartments | BuildingKind.Civic | BuildingKind.Commercial =>
      val (inRow, flat) = (isInRow, flatShare)
      // an old block, whose wings are no wider than light comes in
      if (inRows.shape != RoofShape.Flat && !(flat > 0.6) && walls <= 24 && (inRow || whole.holes.nonEmpty) && (area > 1500 || kind == BuildingKind.Commercial) && whole.wing < RoofCustom.widestWing)
        return inRows.copy(shape = RoofShape.Hipped, slope = if (inRows.slope > 0) inRows.slope else UsualRoof.slope)
      if (kind == BuildingKind.Commercial) return UsualRoof.flat()
      val ofLand = if (inRow || kind == BuildingKind.Civic) inRows else if (kind == BuildingKind.House || walls < 15.5) alone else flats
      if (kind != BuildingKind.House && (walls > 24 || area > 1500) || flat > 0.6) if (ofLand.shape == RoofShape.Flat) ofLand else UsualRoof.flat()
      else if (ofLand.shape == RoofShape.Flat && flat < 0.4) sloping
      else if (ofLand.shape == RoofShape.Gabled && area > 400 && !inRow) ofLand.copy(shape = RoofShape.Hipped)
      else ofLand
    case BuildingKind.Church => sloping.copy(shape = RoofShape.Gabled, slope = Math.toRadians(50))
    case BuildingKind.Tower if area < 250 => sloping.copy(shape = RoofShape.Pyramidal)
    case BuildingKind.Greenhouse => UsualRoof.gabled(30, RoofMaterial.Glass)
    case _ => UsualRoof.flat()
  }

  /** what a land does where it does not roof flat */
  def sloping: UsualRoof =
    if (alone.shape != RoofShape.Flat) alone else if (inRows.shape != RoofShape.Flat) inRows else UsualRoof(RoofShape.Gabled, UsualRoof.slope, RoofMaterial.Tiles)

  /** Of a roof whose shape is told, where `usual` is what [[roof]] would be.
   *
   * @return null for what no custom of a land tells: a dome, a spire, a works */
  def material(shape: RoofShape, kind: BuildingKind, usual: UsualRoof): RoofMaterial | Null = {
    val isOfItsOwn = shape match {
      case RoofShape.Dome | RoofShape.Onion | RoofShape.Round | RoofShape.Sawtooth => true
      case _ => kind == BuildingKind.Tower || kind == BuildingKind.Canopy || kind == BuildingKind.Industrial || kind == BuildingKind.Monument
    }
    if (isOfItsOwn) null
    else if ((shape == RoofShape.Flat) == (usual.shape == RoofShape.Flat)) usual.material
    else if (shape == RoofShape.Flat) RoofMaterial.Felt else sloping.material
  }
}


object RoofCustom {

  import GeoBox.ofLand as box
  import RoofMaterial.*
  import UsualRoof.{flat, gabled, hipped}

  /** metres */
  private val widestWing = 22.0

  /** of the middle of Europe */
  val usual: RoofCustom = RoofCustom(alone = gabled(39, Tiles), inRows = gabled(39, Tiles))

  /** by boxes around lands, the first that has the place: coarse at borders */
  def at(place: GeoPoint | Null): RoofCustom = if (place == null) usual else lands.find((boxes, _) => boxes.exists(_.contains(place))).fold(usual)(_(1))

  private val lands: ArraySeq[(ArraySeq[GeoBox], RoofCustom)] = ArraySeq(
    // the Alps: low, for the snow stays on them, and of stone
    ArraySeq(box(45.7, 46.85, 6.4, 9.5), box(46, 47.5, 9.5, 13.6)) -> RoofCustom(gabled(25, Slates), gabled(25, Slates), gabled(22, Slates), flatLevels = 4),
    // Britain and Ireland
    ArraySeq(box(49.9, 61, -11, 1.8)) -> RoofCustom(gabled(36, Tiles), gabled(36, Slates), flatLevels = 2),
    // the north of France
    ArraySeq(box(47, 49.9, -5.2, 4.5)) -> RoofCustom(gabled(42, Slates), UsualRoof(RoofShape.Mansard, 0, Metal)),
    // Scandinavia, the Baltic lands, Iceland
    ArraySeq(box(54.5, 71.5, 4.5, 28), box(59, 71.5, 28, 30), box(63, 67, -25, -13)) -> RoofCustom(gabled(33, Tiles), gabled(30, Metal), flatLevels = 4),
    // the east of Europe, Siberia, Kazakhstan
    ArraySeq(box(44.4, 78, 23.5, 180), box(43, 44.4, 33, 97), box(60, 72, -180, -168)) -> RoofCustom(gabled(33, Metal), gabled(24, Metal)),
    // North Africa and the Near East, Iran, India: a terrace over the house
    ArraySeq(box(12, 35.2, -17.5, 92), box(35.2, 36, -7, 11.5), box(36, 37.4, -2, 11.5), box(35.2, 37.6, 35.7, 75), box(7.5, 12, 76, 81)) -> RoofCustom(flat(Concrete), flat(Concrete), flat(Concrete), flatLevels = 4),
    // the Mediterranean
    ArraySeq(box(35.2, 44.4, -9.6, 33), box(44.4, 45.7, 6.4, 14.5)) -> RoofCustom(hipped(19, Tiles), gabled(19, Tiles), flatLevels = 4),
    // Africa south of the Sahara
    ArraySeq(box(-35, 12, -17.5, 52)) -> RoofCustom(gabled(18, Metal), gabled(14, Metal), houseLevels = 1, flatLevels = 2),
    // Japan
    ArraySeq(box(30, 45.6, 129.4, 146)) -> RoofCustom(gabled(27, DarkTiles), flat(), flatLevels = 3),
    // China, Korea
    ArraySeq(box(22.7, 44.4, 97, 129.4)) -> RoofCustom(gabled(27, DarkTiles), gabled(27, DarkTiles)),
    // the south-east of Asia
    ArraySeq(box(-10.8, 22.7, 92, 141)) -> RoofCustom(hipped(27, Tiles), gabled(24, Metal), flatLevels = 3),
    // Australia, New Zealand
    ArraySeq(box(-48, -10.8, 112, 179)) -> RoofCustom(hipped(24, Metal), flat(), houseLevels = 1, flatLevels = 2),
    // Mexico
    ArraySeq(box(14, 25.9, -118, -86.5), box(25.9, 29.4, -115, -101.5), box(29.4, 31.3, -115, -107)) -> RoofCustom(flat(Concrete), flat(Concrete), flat(Concrete), houseLevels = 1, flatLevels = 2),
    // the west and the south-west of North America
    ArraySeq(box(29.4, 42, -125, -102.5)) -> RoofCustom(hipped(19, Shingles), flat(), flatLevels = 3),
    // the rest of it
    ArraySeq(box(24.4, 72, -168, -52)) -> RoofCustom(gabled(32, Shingles), flat(), flatLevels = 3),
    // South America, the Caribbean
    ArraySeq(box(-56, 24.4, -92, -34)) -> RoofCustom(hipped(20, Tiles), flat(Concrete), flatLevels = 3))
}
