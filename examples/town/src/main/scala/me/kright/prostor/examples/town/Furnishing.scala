package me.kright.prostor.examples.town

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Where in the streets of a plan things stand: along the kerbs, on the walls of narrow streets, and trees around the town.
 *
 * @param square the middle of its fountain, with lanterns around */
final class Furnishing(plan: TownPlan, houses: ArraySeq[House], ground: TownGround, square: Placement) {
  private val random = new Random(21)

  /** the kerbs of the blocks and of the outer side of the ring, by the street that they are at */
  private val kerbs: ArraySeq[(kind: StreetKind, kerb: Wall)] = {
    val ofBlocks = for ((outline, kinds) <- plan.kerbs.zip(plan.kinds); i <- 0 until outline.size) yield (kind = kinds(i), kerb = new Wall(outline.corner(i), outline.corner(i + 1)))
    // the ring is seen from its inner side
    val edge = plan.edge
    ofBlocks ++ ArraySeq.tabulate(edge.size)(i => (kind = StreetKind.Avenue, kerb = new Wall(edge.corner(i + 1), edge.corner(i))))
  }

  /** at a kerb, looks at the road
   *
   * @param behind metres from the kerb
   * @param end    metres that are free before each crossing
   * @param shift  of the first one, a share of `every` */
  private def along(kind: StreetKind, behind: Double, every: Double, end: Double, shift: Double = 0.5): ArraySeq[Placement] = {
    for ((ofStreet, kerb) <- kerbs if ofStreet == kind; count = ((kerb.length - 2 * end) / every).toInt; i <- 0 until count)
      yield facing(kerb, end + (kerb.length - 2 * end - count * every) / 2 + (i + shift) * every, TownPlan.kerb, out = -behind)
  }

  /** looks away from a wall */
  private def facing(wall: Wall, u: Double, y: Double, out: Double = 0): Placement = {
    val place = wall.at(u, y, out)
    Placement.at(place.x, place.y, place.z, wall.yaw)
  }

  val lanterns: ArraySeq[Placement] =
    along(StreetKind.Main, behind = 0.7, every = 22, end = 6) ++ along(StreetKind.Edge, behind = 0.8, every = 17, end = 6) ++ along(StreetKind.Avenue, behind = 1.2, every = 30, end = 8, shift = 0.5) ++
      ArraySeq.tabulate(4)(i => square * Placement.at(0, 0, 0, yaw = i * Math.PI / 2 + 0.3) * Placement.at(0, 0, 5.6))

  /** along the avenue and on the meadow */
  val trees: ArraySeq[Placement] = {
    val ofAvenue = along(StreetKind.Avenue, behind = 1.6, every = 10, end = 5).filter(tree => lanterns.forall(lantern => (lantern.pose.origin - tree.pose.origin).norm > 3.2))
    val ofMeadow = ArraySeq.fill(420) {
      val angle = random.nextDouble() * 2 * Math.PI
      val away = 185 + 260 * Math.pow(random.nextDouble(), 1.5)
      val (x, z) = (-15 + away * Math.sin(angle), 85 + away * 1.15 * Math.cos(angle))
      (x, z)
    }.filter((x, z) => plan.edge.distance(x, z) > 9 && plan.edge.distance(x, z) < TownGround.meadow - 2).map((x, z) => Placement.at(x, TownPlan.kerb, z))
    (ofAvenue ++ ofMeadow).map(tree => tree.copy(pose = Placement.at(tree.pose.origin.x, tree.pose.origin.y, tree.pose.origin.z, yaw = random.nextDouble() * 6).pose, scale = random.between(0.85, 1.15)))
  }

  /** of the woods where the hills begin */
  val woods: ArraySeq[Placement] = ArraySeq.fill(32000)((random.between(-560.0, 530.0), random.between(-520.0, 690.0))).filter { (x, z) =>
    val away = plan.edge.distance(x, z)
    away > TownGround.meadow + 5 && away < 370 && ground.isWood(x, z)
  }.map((x, z) => Placement.at(x, ground.height(x, z) - 0.3, z, yaw = random.nextDouble() * 6, scale = random.between(1.0, 1.7)))

  /** every other wall has the lanterns of a narrow street, on both sides in turns */
  val wallLanterns: ArraySeq[Placement] = {
    for ((front, kinds) <- plan.fronts.zip(plan.kinds); i <- 0 until front.size if kinds(i) == StreetKind.Lane;
         wall = new Wall(front.corner(i), front.corner(i + 1)); count = Math.max(1, (wall.length / 38).toInt); k <- 0 until count)
      // the one across the street is half a step on, seen from the other side
      yield facing(wall, (k + 0.27) * wall.length / count, y = 4.3)
  }

  private val pavements = along(StreetKind.Edge, behind = 1.9, every = 2.9, end = 7)
  /** in groups of three */
  val cafes: ArraySeq[Placement] = pavements.zipWithIndex.collect { case (place, i) if i / 3 % 3 == 0 && isFree(place, 1.7) => place }

  val benches: ArraySeq[Placement] = (along(StreetKind.Avenue, behind = 2.4, every = 30, end = 8, shift = 0.32) ++ along(StreetKind.Main, behind = 0.75, every = 22, end = 6, shift = 0.22)).filter(isFree(_, 1.6))

  /** under the awnings of what has guests, beside its door */
  val tables: ArraySeq[Placement] = for (house <- houses if house.trade == Trade.Cafe; front <- house.fronts; count = (front.length / 2.3).toInt; i <- 0 until count;
                                         u = (i + 0.5) * front.length / count if Math.abs(u - front.length / 2) > 1.4;
                                         place = facing(front, u, TownPlan.kerb, out = 1.25) if pavementAt(front, u) > 3) yield place

  val tubs: ArraySeq[Placement] = pavements.zipWithIndex.collect { case (place, i) if i / 3 % 3 == 1 && i % 3 == 1 && isFree(place, 1) => place } ++
    along(StreetKind.Main, behind = 2.9, every = 11, end = 6).filter(tub => isFree(tub, 0.8) && tables.forall(table => (table.pose.origin - tub.pose.origin).norm > 1.7))

  /** before every third shop, and all of those that sell them */
  val bicycles: ArraySeq[Placement] = for (house <- houses if house.trade != null && house.trade != Trade.Cafe && (house.trade == Trade.Bicycles || house.seed % 3 == 0); front <- house.fronts.take(1);
                                           i <- 0 to (house.seed & 1); u = 1.1 + 2.1 * i if u < front.length / 2 - 1.5 && pavementAt(front, u) > 1.5) yield facing(front, u, TownPlan.kerb, out = 0.42)

  /** Strings of flags from house to house over the streets that lead to the square and to the church. */
  val flags: ArraySeq[(from: Pga3dPoint, to: Pga3dPoint)] = {
    val walls = for ((front, kinds) <- plan.fronts.zip(plan.kinds); i <- 0 until front.size if kinds(i) == StreetKind.Main) yield new Wall(front.corner(i), front.corner(i + 1))
    // each street from one of its sides
    for (wall <- walls if wall.outwards.x > 0.3; count = (wall.length / 24).toInt; i <- 0 until count; from = wall.at((i + 0.5) * wall.length / count, 7.4);
         to <- walls.flatMap(acrossFrom(from, wall.outwards, _)).headOption) yield (from = from, to = to)
  }

  private def acrossFrom(from: Pga3dPoint, way: Pga3dVector, wall: Wall): Option[Pga3dPoint] = {
    val against = way.antiDotI(wall.outwards)
    if (against > -0.9) return None

    val metres = (wall.from - from).antiDotI(wall.outwards) / against
    val u = (from + way * metres - wall.from).antiDotI(wall.along)
    Option.when(metres > 0 && metres < 25 && u > 1 && u < wall.length - 1)(from + way * metres)
  }

  /** metres from a wall to the road */
  private def pavementAt(front: Wall, u: Double): Double = {
    val place = front.at(u, 0)
    -plan.kerbs.map(_.distance(place.x, place.z)).min
  }

  private def isFree(place: Placement, metres: Double): Boolean =
    (lanterns ++ trees).forall(other => (other.pose.origin - place.pose.origin).norm > metres)

  val obstacles: ArraySeq[Obstacle] =
    lanterns.map(Obstacle.post(_, 0.2)) ++ (trees ++ woods).map(Obstacle.post(_, StreetThings.trunk)) ++ cafes.map(Obstacle.post(_, 0.75)) ++ benches.map(Obstacle.box(_, width = 1.8, length = 0.6)) ++ tubs.map(Obstacle.post(_, 0.42)) ++
      tables.map(Obstacle.post(_, 0.75)) ++ bicycles.map(Obstacle.box(_, width = 1.7, length = 0.4))
}
