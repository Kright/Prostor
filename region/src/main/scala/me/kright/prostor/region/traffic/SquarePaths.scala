package me.kright.prostor.region.traffic

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.region.site.Chance
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq
import scala.util.hashing.byteswap64

/** Ways over squares, where a map has none: a crooked net, for people go there as they like. */
object SquarePaths {
  /** metres between its knots */
  private inline val step = 15.0

  /** what is drawn as a square and is large enough to go about on it */
  def isWide(area: RegionArea): Boolean = area.kind == AreaKind.Square && area.wholeArea > 700

  def of(plan: RegionCell): ArraySeq[Street] = plan.areas.filter(isWide).flatMap { area =>
    val box = area.shape.toJts.getEnvelopeInternal.nn
    val houses = plan.buildings.filter(house => house.minHeight < 2 && house.shape.toJts.getEnvelopeInternal.nn.intersects(box))
    def isOpen(at: GroundPoint): Boolean = area.shape.contains(at.x, at.z) && !houses.exists(_.shape.contains(at.x, at.z))
    val found = ArraySeq.newBuilder[Street]
    for (ix <- Math.floor(box.getMinX / step).toInt to Math.ceil(box.getMaxX / step).toInt; iz <- Math.floor(box.getMinY / step).toInt to Math.ceil(box.getMaxY / step).toInt) {
      val from = knot(ix, iz)
      for ((toX, toZ) <- ArraySeq((ix + 1, iz), (ix, iz + 1), if (Chance.of(idOf(ix, iz), "aslant") < 0.5) (ix + 1, iz + 1) else (ix - 1, iz + 1))) {
        val to = knot(toX, toZ)
        if ((0 to 8).forall(i => isOpen(from + (to - from) * (i / 8.0))))
          found += Street(idOf(ix, iz), new GroundLine(FlatArray(from, to)), Array(idOf(ix, iz), idOf(toX, toZ)), StreetKind.Footway, width = 3, lanes = 0)
      }
    }
    found.result()
  }

  private def knot(ix: Int, iz: Int): GroundPoint = {
    val id = idOf(ix, iz)
    GroundPoint((ix + 0.6 * (Chance.of(id, "x") - 0.5)) * step, (iz + 0.6 * (Chance.of(id, "z") - 0.5)) * step)
  }

  /** below 0, where no map has a node */
  private def idOf(ix: Int, iz: Int): Long = byteswap64(ix.toLong << 32 | iz & 0xffffffffL) | Long.MinValue
}
