package me.kright.prostor.examples.town

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** Streets, pavements and yards of a plan, and the hills around it. Its zero is the road.
 *
 * @param tram the way of its rails */
final class TownGround(plan: TownPlan, tram: ArraySeq[Pga3dPoint]) {
  /** the inner edge of the asphalt of the ring */
  private val asphaltFrom = plan.edge.inset(_ => plan.ring.kind.road - 0.6)
  private val hills = HeightMap.around(half = 1500, cell = 30)((x, z) => hill(plan.edge.distance(x, z), x, z))

  /** where wheels stand */
  def height(x: Double, z: Double): Double =
    if (plan.edge.distance(x, z) < TownGround.meadow) plan.height(x, z) else hills.height(x, z)

  /** what [[model]] shows there */
  def surface(x: Double, z: Double): RoadSurface = {
    val out = plan.edge.distance(x, z)
    if (out > TownGround.walk) RoadSurface.Grass
    else if (out > 0 || plan.isOnPavement(x, z)) RoadSurface.Slabs
    else if (asphaltFrom.distance(x, z) > 0) RoadSurface.Asphalt
    else RoadSurface.Setts
  }

  /** Under the town it lies deeper; at the end of the meadow it comes up to it. */
  private def hill(away: Double, x: Double, z: Double): Double = {
    val rise = MathUtil.smoothStep(Math.clamp((away - 130) / 900, 0.0, 1.0))
    val waves = 0.55 + 0.25 * Math.sin(x / 260 + 1.3 * Math.sin(z / 390)) + 0.2 * Math.sin(z / 170 + 0.6 + Math.sin(x / 210))
    // ribs and hollows
    val ribs = 0.10 * Math.sin(x / 71 + 1.7 * Math.sin(z / 88)) + 0.07 * Math.sin(z / 43 + 2 * Math.sin(x / 57)) + 0.04 * Math.sin((x + z) / 29 + Math.sin(z / 31))
    val under = -0.5 * (1 - MathUtil.smoothStep(Math.clamp((away - TownGround.meadow + 45) / 40, 0.0, 1.0)))
    val height = under + TownPlan.kerb - 0.01 + 190 * rise * (waves + ribs)
    // the crowns of a wood, seen from far away
    height + wood(x, z, height) * MathUtil.smoothStep(Math.clamp((away - 330) / 60, 0.0, 1.0)) * (9 + 5 * Math.sin(x * 12.9 + z * 78.2))
  }

  /** is there wood, whose trees stand each by itself near the town */
  def isWood(x: Double, z: Double): Boolean = wood(x, z, height(x, z)) > 0.5

  /** 1 where there is wood */
  private def wood(x: Double, z: Double, height: Double): Double =
    MathUtil.smoothStep(Math.clamp(3 * Math.sin(x / 83 + 2 * Math.sin(z / 140)) * Math.sin(z / 97 + 1) + 0.8 * Math.sin(x / 24 + 2 * Math.sin(z / 33)) + (height - 45) / 25, 0.0, 1.0)) * MathUtil.smoothStep(Math.clamp((height - 2) / 6, 0.0, 1.0))

  def model(materials: TownMaterials)(using Arena): Model = Model(Node("ground", children = ArraySeq(
    Node("roads", parts = roads(materials)),
    Node("blocks", parts = blocks(materials)),
    Node("lines", parts = lines(materials)),
    Node("land", parts = hills.tiles("land").map(tile => MeshPart(tile.colored(landColor), materials.land))))))

  /** woods, and fields that lie askew, each of its own crop */
  private def landColor(place: Pga3dPoint, normal: Pga3dVector): LinearColor = {
    val row = Math.floor((0.35 * place.x + 0.94 * place.z) / 90)
    val column = Math.floor((0.94 * place.x - 0.35 * place.z + 53 * row) / 140)
    val crop = TownGround.crops(Math.floorMod((7 * row + 3 * column).toInt, TownGround.crops.size))
    val trees = wood(place.x, place.z, place.y)

    def mixed(field: Double, dark: Double): Double = MathUtil.interpolate(field, dark, trees)

    LinearColor(mixed(crop.r, 0.022), mixed(crop.g, 0.042), mixed(crop.b, 0.013))
  }

  private def roads(materials: TownMaterials)(using Arena): ArraySeq[MeshPart] = {
    val (setts, asphalt, slabs, grass, stones) = (new Surfaces, new Surfaces, new Surfaces, new Surfaces, new Surfaces)
    flat(setts, asphaltFrom, 0)
    band(asphalt, plan.edge, asphaltFrom, 0)
    kerb(stones, plan.edge, isOutside = true)
    val walk = plan.edge.inset(_ => -TownGround.walk)
    band(slabs, walk, plan.edge.inset(_ => -TownGround.stone), TownPlan.kerb)
    band(grass, plan.edge.inset(_ => -TownGround.meadow), walk, TownPlan.kerb)
    ArraySeq(
      MeshPart(setts.mesh("setts"), materials.setts), MeshPart(asphalt.mesh("asphalt"), materials.asphalt), MeshPart(slabs.mesh("walk"), materials.slabs),
      MeshPart(grass.mesh("meadow"), materials.grass), MeshPart(stones.mesh("kerb"), materials.facade))
  }

  private def blocks(materials: TownMaterials)(using Arena): ArraySeq[MeshPart] = {
    val (slabs, grass, stones) = (new Surfaces, new Surfaces, new Surfaces)
    for ((outline, front) <- plan.kerbs.zip(plan.fronts)) {
      kerb(stones, outline, isOutside = false)
      flat(slabs, outline.inset(_ => TownGround.stone), TownPlan.kerb)
      val yard = front.inset(_ => Wall.depth + 1.5)
      if (yard.corners.forall(corner => front.distance(corner.x, corner.z) < -Wall.depth)) flat(grass, yard, TownPlan.kerb + 0.03)
    }
    ArraySeq(MeshPart(slabs.mesh("pavements"), materials.slabs), MeshPart(grass.mesh("yards"), materials.grass), MeshPart(stones.mesh("kerbs"), materials.facade))
  }

  /** What lies in the road, cut into short pieces, as a marking wants it: the rails, crossings for those who walk, and rings of light stones on the square. */
  private def lines(materials: TownMaterials)(using Arena): ArraySeq[MeshPart] = {
    val (rails, grooves, stones) = (new Surfaces, new Surfaces, new Surfaces)

    /** @param aside metres to the right of the way */
    def strip(to: Surfaces, way: ArraySeq[Pga3dPoint], aside: Double, width: Double): Unit = {
      val rights = way.indices.map(i => Pga3dVector.crossRightHanded(way(Math.min(i + 1, way.size - 1)) - way(Math.max(i - 1, 0)), Pga3dVector(0, 1, 0)).normalizedByNorm)
      for (i <- 1 until way.size) {
        to.face(TownGround.plain, way(i - 1) + rights(i - 1) * aside, way(i - 1) + rights(i - 1) * (aside + width), way(i) + rights(i) * (aside + width), way(i) + rights(i) * aside)
      }
    }

    val way = TownGround.rounded(tram, radius = 16)
    for (side <- Seq(-0.75, 0.68)) {
      strip(rails, way, side, 0.07)
      strip(grooves, way, side + (if (side < 0) 0.07 else -0.045), 0.045)
    }
    for (radius <- Seq(12.0, 24.0)) strip(stones, ArraySeq.tabulate(73)(i => Pga3dPoint(-3 + radius * Math.sin(i * Math.PI / 36), 0, 2 + radius * Math.cos(i * Math.PI / 36))), 0, 0.42)
    for (i <- 0 until 12; angle = i * Math.PI / 6 + 0.26; (sin, cos) = (Math.sin(angle), Math.cos(angle)))
      strip(stones, ArraySeq(12.0, 18.0, 24.0).map(away => Pga3dPoint(-3 + away * sin, 0, 2 + away * cos)), -0.16, 0.32)
    for (street <- plan.streets if street.kind == StreetKind.Main; (from, to) <- Seq((street.path.head, street.path(1)), (street.path.last, street.path(street.path.size - 2)))) {
      val along = (to - from).normalizedByNorm
      val across = Outline.outwards(along)
      for (i <- -4 to 4) strip(stones, ArraySeq(9.0, 12.0).map(away => from + along * away + across * (i * 1.05 - 0.27)), 0, 0.54)
    }
    for ((from, to) <- plan.ring.path.zip(plan.ring.path.tail); way = (to - from).normalizedByNorm; i <- 1 until ((to - from).norm / 9).toInt)
      strip(stones, ArraySeq(from + way * (9.0 * i), from + way * (9.0 * i + 3)), -0.07, 0.14)
    ArraySeq(MeshPart(rails.mesh("rails"), materials.rail), MeshPart(grooves.mesh("grooves"), materials.groove), MeshPart(stones.mesh("lines"), materials.line))
  }

  private def kerb(to: Surfaces, outline: Outline, isOutside: Boolean): Unit = {
    val coat = Coat(LinearColor(0.36, 0.35, 0.32), Finish.Stone)
    val side = if (isOutside) -1 else 1
    val inner = outline.inset(_ => TownGround.stone * side)
    if (isOutside) band(to, inner, outline, TownPlan.kerb, coat) else band(to, outline, inner, TownPlan.kerb, coat)
    for (i <- 0 until outline.size; (a, b) = (outline.corner(i), outline.corner(i + 1))) {
      val (left, right) = if (isOutside) (b, a) else (a, b)
      to.face(coat, left, right, raised(right, TownPlan.kerb), raised(left, TownPlan.kerb))
    }
  }

  private def flat(to: Surfaces, outline: Outline, y: Double): Unit = to.face(TownGround.plain, outline.corners.map(raised(_, y))*)

  /** what lies between two outlines of as many sides */
  private def band(to: Surfaces, outer: Outline, inner: Outline, y: Double, coat: Coat = TownGround.plain): Unit = {
    for (i <- 0 until outer.size) {
      to.face(coat, Seq(outer.corner(i), outer.corner(i + 1), inner.corner(i + 1), inner.corner(i)).map(raised(_, y))*)
    }
  }

  private def raised(point: Pga3dPoint, y: Double): Pga3dPoint = Pga3dPoint(point.x, y, point.z)
}


object TownGround {
  /** metres of a kerb seen from above */
  private val stone = 0.28
  /** metres of the pavement at the outer side of the ring */
  val walk = 4.0
  /** metres from the ring to where the hills begin */
  val meadow = 70.0
  /** meadows, straw and young corn */
  private val crops = ArraySeq(LinearColor(0.10, 0.14, 0.035), LinearColor(0.12, 0.15, 0.04), LinearColor(0.21, 0.175, 0.065), LinearColor(0.075, 0.12, 0.03), LinearColor(0.15, 0.155, 0.045))

  /** a way whose corners are bent, with a point at least each 10 m */
  private def rounded(way: ArraySeq[Pga3dPoint], radius: Double): ArraySeq[Pga3dPoint] = {
    val bends = for (i <- 1 until way.size - 1) yield {
      val (before, after) = (way(i) - way(i - 1), way(i + 1) - way(i))
      val cut = Math.min(radius, 0.45 * Math.min(before.norm, after.norm))
      val (from, to) = (way(i) - before.normalizedByNorm * cut, way(i) + after.normalizedByNorm * cut)
      ArraySeq.tabulate(9) { k =>
        val t = k / 8.0
        from + (way(i) - from) * (2 * t * (1 - t)) + (to - from) * (t * t)
      }
    }
    val knots = way.head +: bends.flatten.to(ArraySeq) :+ way.last
    knots.head +: knots.zip(knots.tail).flatMap { (from, to) =>
      val steps = Math.ceil((to - from).norm / 10).toInt
      ArraySeq.range(1, steps + 1).map(k => from + (to - from) * (k.toDouble / steps))
    }
  }

  private val plain = Coat(LinearColor.white, Finish.Paint)
}
