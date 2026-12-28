package me.kright.prostor.examples.town

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.Pga3dPoint

import scala.collection.immutable.ArraySeq

/** Streets, and the blocks of houses between them.
 *
 * @param blocks each by the crossings around it
 * @param ring   the street around all of it: outside is grass */
final class TownPlan(val streets: ArraySeq[TownStreet], blocks: ArraySeq[ArraySeq[Pga3dPoint]], val ring: TownStreet) {
  val kinds: ArraySeq[ArraySeq[StreetKind]] = blocks.map { corners =>
    val shape = Outline.of(corners)
    ArraySeq.tabulate(shape.size)(i => between(shape.corner(i), shape.corner(i + 1)))
  }

  /** where the pavement of a block begins */
  val kerbs: ArraySeq[Outline] = inset(_.road / 2)

  /** where its houses stand */
  val fronts: ArraySeq[Outline] = inset(kind => kind.width / 2)

  /** the outer kerb of the ring */
  val edge: Outline = Outline.of(ring.path.dropRight(1)).inset(_ => -ring.kind.road / 2)

  /** Of the ground: a kerb that a wheel climbs in a tenth of a metre. */
  def height(x: Double, z: Double): Double = {
    var over = edge.distance(x, z)
    var i = 0
    while (i < kerbs.size && over < TownPlan.climb) {
      over = Math.max(over, -kerbs(i).distance(x, z))
      i += 1
    }
    TownPlan.kerb * MathUtil.smoothStep(Math.clamp(over / TownPlan.climb, 0.0, 1.0))
  }

  /** on that of a block, or in its yard */
  def isOnPavement(x: Double, z: Double): Boolean = kerbs.exists(_.distance(x, z) < 0)

  private def inset(by: StreetKind => Double): ArraySeq[Outline] =
    for ((corners, kindsOfSides) <- blocks.zip(kinds)) yield Outline.of(corners).inset(side => by(kindsOfSides(side)))

  private def between(from: Pga3dPoint, to: Pga3dPoint): StreetKind =
    streets.find(_.goes(from, to)).getOrElse(throw new IllegalArgumentException(s"no street goes from x ${from.x}, z ${from.z} to x ${to.x}, z ${to.z}")).kind
}


object TownPlan {
  /** metres of a pavement over the road */
  val kerb = 0.1
  private val climb = 0.1
}
