package me.kright.prostor.examples.town

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.examples.town.StreetKind.*

import scala.collection.immutable.ArraySeq

/** The plan of the example, metres: x to the left, z ahead of who starts on the square, whose middle is about zero. A street ahead leads to a church, one back to a gate, and an avenue goes round all. */
object OldTown {
  private def at(x: Double, z: Double): Pga3dPoint = Pga3dPoint(x, 0, z)

  // around the square, from its left corner behind: b, d, f and h are where streets go out
  private val (a, b, c, d) = (at(40, -38), at(41, 2), at(35, 40), at(-6, 44))
  private val (e, f, g, h) = (at(-42, 40), at(-46, 4), at(-42, -38), at(0, -42))
  // the street to the church, and the place round it
  private val (i, j, k) = (at(-9, 98), at(4, 152), at(2, 196))
  private val (kRight, kLeft, kFarLeft, kFarRight) = (at(-36, 200), at(40, 198), at(38, 244), at(-38, 246))
  // the avenue: at the right side, from behind, at the far one, at the left one
  private val (r0, r1, r2, r3, r4) = (at(-120, -112), at(-152, -84), at(-164, -40), at(-168, 10), at(-165, 64))
  private val (r5, r6, r7, r8) = (at(-158, 112), at(-148, 176), at(-128, 238), at(-92, 278))
  private val (far, l0, l1, l2, l3) = (at(0, 292), at(78, 276), at(114, 230), at(127, 170), at(131, 112))
  private val (l4, l5, l6, l7, behind) = (at(132, 56), at(130, -4), at(118, -62), at(84, -104), at(4, -118))
  // crossings of lanes
  private val (p, m, n, q, s) = (at(-98, 9), at(-84, 92), at(-78, 162), at(64, 104), at(67, 160))

  val avenue: TownStreet = TownStreet(Avenue, r0, r1, r2, r3, r4, r5, r6, r7, r8, far, l0, l1, l2, l3, l4, l5, l6, l7, behind, r0)
  /** in by the gate, over the square and by the church to the avenue */
  val tram: ArraySeq[Pga3dPoint] = ArraySeq(behind, h, d, i, j, k, at(-25, 201), at(-27, 238), kFarRight, r8)

  val plan: TownPlan = new TownPlan(
    streets = ArraySeq(
      avenue,
      TownStreet(Main, d, i, j, k),
      TownStreet(Edge, a, b, c, d, e, f, g, h, a),
      TownStreet(Main, h, behind),
      TownStreet(Edge, k, kRight, kFarRight, kFarLeft, kLeft, k),
      TownStreet(Main, kFarRight, r8), TownStreet(Main, kFarLeft, l0),
      TownStreet(Lane, f, p, r3), TownStreet(Lane, g, r2), TownStreet(Lane, e, m, r5), TownStreet(Lane, i, m, p), TownStreet(Lane, m, n, r6), TownStreet(Lane, j, n, kRight),
      TownStreet(Lane, a, l6), TownStreet(Lane, b, l5), TownStreet(Lane, c, q, l3), TownStreet(Lane, i, q, s, l2), TownStreet(Lane, j, s, kLeft)),
    blocks = ArraySeq(
      ArraySeq(a, h, behind, l7, l6), ArraySeq(h, g, r2, r1, r0, behind), ArraySeq(f, g, r2, r3, p),
      ArraySeq(f, p, m, e), ArraySeq(p, r3, r4, r5, m), ArraySeq(e, m, i, d), ArraySeq(m, r5, r6, n), ArraySeq(i, m, n, j),
      ArraySeq(j, n, kRight, k), ArraySeq(n, r6, r7, r8, kFarRight, kRight), ArraySeq(kFarRight, r8, far, l0, kFarLeft),
      ArraySeq(a, l6, l5, b), ArraySeq(b, l5, l4, l3, q, c), ArraySeq(c, q, i, d), ArraySeq(q, l3, l2, s), ArraySeq(i, q, s, j),
      ArraySeq(j, s, kLeft, k), ArraySeq(s, l2, l1, l0, kFarLeft, kLeft)),
    ring = avenue)
}
