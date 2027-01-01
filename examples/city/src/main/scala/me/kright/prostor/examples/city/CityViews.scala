package me.kright.prostor.examples.city

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.region.site.GroundUse
import me.kright.prostor.region.{GroundPoint, Region, RegionCell, Street}
import me.kright.prostor.scenery.SceneryLand

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Places to look from that any city has, found by its map, which takes a second: ask for the [[middle]] beside the loop first. For pictures and for a menu. */
final class CityViews(region: Region) {
  private val land = SceneryLand.of(region)

  /** what is best to be seen, for who does not say */
  lazy val middle: GroundPoint = bridge.getOrElse(GroundPoint(0, 0))

  private lazy val plans: ArraySeq[RegionCell] = region.cells.cells.take(16).map(region.cell)

  /** a long one over water, and not far away */
  private lazy val bridgeStreet: Option[Street] = {
    val bridges = for (plan <- plans; street <- plan.streets if street.isBridge && plan.contains(street.line.points(0)) && street.line.length > 60 && isWet(middleOf(street))) yield street
    bridges.maxByOption(street => street.line.length - middleOf(street).length)
  }

  /** else its view `river` is that of the roofs */
  def hasRiver: Boolean = bridgeStreet.nonEmpty

  private def bridge: Option[GroundPoint] = bridgeStreet.map(middleOf)

  private def middleOf(street: Street): GroundPoint = {
    val points = street.line.points
    (points(0) + points(points.size - 1)) * 0.5
  }

  private def isWet(place: GroundPoint): Boolean = region.heights.water(place.x, place.z) > region.heights.bed(place.x, place.z) + 0.3

  /** round the middle of a town, or higher and wider over a whole land */
  def tour: CityTour = {
    val side = Math.min(region.cells.east - region.cells.west, region.cells.south - region.cells.north)
    new CityTour(middle, radius = if (side < CityViews.sideOfLand) 520 else 0.05 * side, tops)
  }

  private lazy val tops: ArraySeq[Pga3dPoint] =
    for (plan <- plans; house <- plan.buildings if house.height > 40) yield house.foot.at(land.surface(house.foot.x, house.foot.z) + house.height)

  /** null for a name that is none */
  def named(name: String): CityEye | Null = name match {
    case "tour" => tour.at(land)
    case "above" => over(GroundPoint(middle.x + 250, middle.z + 700), height = 420, to = middle, toHeight = 0)
    case "far" => over(GroundPoint(middle.x + 500, middle.z + 1900), height = 800, to = middle, toHeight = 0)
    case "roofs" => over(GroundPoint(middle.x + 160, middle.z + 150), height = 60, to = GroundPoint(middle.x - 60, middle.z - 60), toHeight = 12)
    case "street" => street
    case "river" => river
    case _ => eye(name)
  }

  private def eye(text: String): CityEye | Null = {
    val told = CityViews.numbersOf(text)
    if (told == null) null else over(told.from, told.height, told.to, told.toHeight)
  }

  private def over(from: GroundPoint, height: Double, to: GroundPoint, toHeight: Double): CityEye =
    CityEye.looking(from.at(land.surface(from.x, from.z) + height), to.at(land.surface(to.x, to.z) + toHeight))

  /** At the height of a man, along a straight piece of a street between houses, not far from the middle. Of the best pieces that place is taken which has no wall right beside it: from two metres a pane is all that one sees. */
  private def street: CityEye = {
    val pieces = for (plan <- plans; houses = plan.buildings.map(_.shape.middle); street <- plan.streets if isWalked(street); i <- 0 until street.line.points.size - 1) yield {
      val (from, to) = (street.line.points(i), street.line.points(i + 1))
      val length = (to - from).length
      if (length < 25) (plan, from, to, 0.0) else {
        val way = (to - from) * (1 / length)
        val beside = houses.map(house => (along = dot(house - from, way), aside = dot(house - from, way.right))).filter(house => house.along > 0 && house.along < 110 && Math.abs(house.aside) < 26)
        val walled = Math.min(beside.count(_.aside > 0), beside.count(_.aside < 0))
        (plan, from, to, 9.0 * Math.min(walled, 8) + 0.4 * Math.min(length, 110) - 0.05 * (from - middle).length)
      }
    }
    if (pieces.isEmpty) return over(GroundPoint(0, 0), 1.7, GroundPoint(0, -10), 1.7)
    val taken = mutable.HashMap.empty[RegionCell, GroundUse]
    val places = for ((plan, from, to, score) <- pieces.sortBy(-_._4).take(40);
                      along <- ArraySeq.range(4, Math.max(5, (to - from).length.toInt - 25), 4);
                      aside <- ArraySeq(1.6, 0.0, -1.6)) yield {
      val way = (to - from) * (1 / (to - from).length)
      val foot = from + way * along + way.right * aside
      val houses = taken.getOrElseUpdate(plan, new GroundUse(plan, step = 0.5)).houses
      (foot, way, score - 0.4 * along + 8 * Array(0, 3, 6).map(ahead => Math.min(houses.metres(foot + way * ahead), 6)).min)
    }
    val (foot, way, _) = places.maxBy(_._3)
    CityEye.looking(foot.at(land.surface(foot.x, foot.z) + CityCamera.manHeight), (foot + way * 60).at(land.surface(foot.x + way.x * 60, foot.z + way.z * 60) + 6))
  }

  private def dot(a: GroundPoint, b: GroundPoint): Double = a.x * b.x + a.z * b.z

  private def isWalked(street: Street): Boolean = !street.isBridge && !street.isTunnel && !street.isPassage && street.width >= 5 && street.width < 11

  /** low over the water, towards the bridge; from the side that has more of it */
  private def river: CityEye = {
    val chosen = bridgeStreet
    if (chosen.isEmpty) return named("roofs").nn
    val points = chosen.get.line.points
    val way = points(points.size - 1) - points(0)
    val aside = way.right * (1 / way.length)
    val places = for (side <- ArraySeq(1, -1); far <- ArraySeq(230, 180, 130, 90, 60)) yield middle + aside * (side * far)
    val from = places.find(isWet).getOrElse(places.last)
    CityEye.looking(from.at(region.heights.water(from.x, from.z) + 11), middle.at(region.heights.water(middle.x, middle.z) + 12))
  }
}


object CityViews {
  val names: ArraySeq[String] = ArraySeq("above", "far", "roofs", "street", "river", "tour")
  /** metres */
  private inline val sideOfLand = 50_000.0
  /** what else is a view, for who reads it */
  val form: String = "x,z,height>x,z,height, as -40,120,1.7>30,80,1.7: metres to the east and south of the middle and over the ground, of the eye and of what it looks at"

  def isView(text: String): Boolean = names.contains(text) || numbersOf(text) != null

  /** null for what is not of that [[form]] */
  private def numbersOf(text: String): (from: GroundPoint, height: Double, to: GroundPoint, toHeight: Double) | Null =
    text.split(">", -1).map(_.split(",", -1).map(_.trim.nn.toDoubleOption.filter(number => Math.abs(number) < 1e6))) match {
      case Array(Array(Some(x), Some(z), Some(height)), Array(Some(toX), Some(toZ), Some(toHeight))) if x != toX || z != toZ => (GroundPoint(x, z), height, GroundPoint(toX, toZ), toHeight)
      case _ => null
    }
}
