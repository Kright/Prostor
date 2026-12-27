package me.kright.prostor.scene.gpu

import me.kright.prostor.scene.{NodeLod, SceneNode, given}

/** Between which distances a node is drawn, by all that it and those above it say. Softly it comes from `comes` to `begin` and goes from `goes` to `end`.
 *
 * @param beginsBy the node whose [[NodeLod]] says so, null for none; so is `endsBy` */
private[scene] final case class LodRange(comes: Double, begin: Double, beginsBy: SceneNode | Null, goes: Double, end: Double, endsBy: SceneNode | Null) {
  /** where both are */
  def within(other: LodRange): LodRange = {
    val later = if (begin >= other.begin) this else other
    val sooner = if (end <= other.end) this else other
    if (later.begin >= sooner.end) LodRange.never(later.beginsBy)
    else LodRange(later.comes, later.begin, later.beginsBy, goes = Math.max(sooner.goes, later.begin), sooner.end, sooner.endsBy)
  }
}


private[scene] object LodRange {
  val all: LodRange = LodRange(0, 0, beginsBy = null, Double.PositiveInfinity, Double.PositiveInfinity, endsBy = null)

  def of(node: SceneNode): LodRange = {
    val own = node.nearestAbove(_.lod != null)
    val ofVersions = node.versionsAbove
    if (own == null) all
    else if (ofVersions == null) of(own, own.lod.nn)
    else {
      val whole = of(ofVersions, ofVersions.lod.nn)
      val version = if (ofVersions eq node) whole else ofVersion(ofVersions, node.versionBelow(ofVersions)).within(whole)
      if (own eq ofVersions) version else of(own, own.lod.nn).within(version)
    }
  }

  private def of(node: SceneNode, own: NodeLod): LodRange =
    between(before = 0, own.begin, own.end, own.band, node)

  /** What the one before goes over is what the next one comes over, to the last bit.
   *
   * @param number of a child of `node`, 0 is the finest */
  private def ofVersion(node: SceneNode, number: Int): LodRange = {
    val own = node.lod.nn

    def from(version: Int): Double = if (version <= 0) 0 else own.distanceOf(version - 1)

    val isLast = number >= node.children.size - 1
    val begin = from(number)
    if (begin.isInfinite) never(node)
    else between(before = from(number - 1), begin, end = if (isLast) Double.PositiveInfinity else from(number + 1), own.band, node)
  }

  private def never(by: SceneNode | Null): LodRange =
    LodRange(Double.PositiveInfinity, Double.PositiveInfinity, by, Double.PositiveInfinity, Double.PositiveInfinity, endsBy = null)

  /** @param before a wide band of `begin` does not reach nearer */
  private def between(before: Double, begin: Double, end: Double, band: Double, by: SceneNode): LodRange = LodRange(
    comes = softFrom(begin, band, before), begin, beginsBy = if (begin == 0) null else by,
    goes = softFrom(end, band, begin), end, endsBy = if (end.isInfinite) null else by)

  private def softFrom(distance: Double, band: Double, least: Double): Double =
    if (distance.isInfinite) distance else Math.max(distance - distance * band, least)
}
