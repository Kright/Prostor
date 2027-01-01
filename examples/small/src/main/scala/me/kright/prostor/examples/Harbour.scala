package me.kright.prostor.examples

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.*
import me.kright.prostor.scenery.*

import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** A village by the sea that no map has: `sbt harbour`, `sbt "harbour 22"` at ten in the evening, `sbt "harbour 12 street"` from the quay. No file is read and no server asked. */
@main def harbour(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val sky = new ScenerySky(HarbourPlan.region.middle, startHour = own.headOption.fold(17.0)(_.toDouble), cloudCover = 0.25)
  val (from, to) = HarbourPlan.views(own.lift(1).getOrElse("near"))
  Using.resource(Scenery.app("Harbour", 1600, 900, run, sky.environment))(app => flyOver(app, sky, HarbourPlan.region, from, to))
}

def flyOver(app: ProstorApp, sky: ScenerySky, region: Region, from: Pga3dPoint, to: Pga3dPoint): Unit = {
  val scenery = new Scenery(app, region)
  val camera = new FlyingCamera(from, speed = 20)
  camera.lookAt(to)
  val eye = new AppEye(app)
  while (app.nextFrame()) {
    camera.fly(app.input, app.dt)
    sky.follow(eye, scenery)
    val view = app.look(camera.pose)
    scenery.follow(view)
    app.draw(view)
  }
}

/** One square kilometre in lists: metres, x to the east, z to the south, 0, 0 in the middle of the quay. */
object HarbourPlan {
  private def at(x: Double, z: Double): GroundPoint = GroundPoint(x, z)
  private def points(of: (Double, Double)*): ArraySeq[GroundPoint] = ArraySeq.from(of).map(at(_, _))

  // ---- the land: hills in the north, a valley for the river, a headland for the lighthouse
  private def riverX(z: Double): Double = 40 + 25 * Math.sin(z / 110)
  private def hill(place: GroundPoint, x: Double, z: Double, high: Double, wide: Double): Double = high * Math.exp(-Math.pow((place - at(x, z)).length / wide, 2))
  private def height(place: GroundPoint): Double = {
    val north = Math.clamp((-place.z - 25) / 440, 0.0, 1.0)
    val valley = Math.exp(-Math.pow((place.x - riverX(place.z)) / 95, 2))
    1.8 + north * north * (3 - 2 * north) * (66 - 48 * valley) + hill(place, 330, 110, 20, 90) + hill(place, -400, -40, 26, 130)
  }

  private val coast = GroundLine.curved(points((-500, 150), (-380, 118), (-250, 55), (-150, 32))).toSeq ++ GroundLine.curved(points((140, 32), (185, 62), (235, 150), (330, 215), (420, 180), (500, 130))).toSeq
  private val waters = ArraySeq(
    RegionWater.of(GroundShape.of(coast ++ points((500, 500), (-500, 500))), WaterKind.Sea),
    RegionWater.along(GroundLine.curved(ArraySeq.tabulate(12)(i => 48 - 49.3 * i).map(z => at(riverX(z), z))), WaterKind.River, width = 9))

  // ---- streets: what shares a point or crosses is a junction
  private val bridgeWest = at(20, -12)
  private val bridgeEast = at(56, -12)
  private val quayWest = GroundLine.curved(points((-500, 95), (-380, 62), (-250, 8), (-150, -12)) :+ bridgeWest)
  private val quayEast = GroundLine.curved(bridgeEast +: points((130, -12), (200, 4), (262, -30), (380, -60), (500, -40)))
  private val churchLane = GroundLine.curved(points((-60, -12), (-62, -60), (-78, -112), (-72, -170), (-100, -240), (-130, -330), (-110, -420), (-120, -500)))
  private val upperLane = GroundLine.curved(points((-78, -112), (-150, -112), (-235, -84), (-300, -30), (-330, 41)))
  private val millLane = GroundLine.curved(points((108, -12), (106, -60), (122, -118), (150, -180), (215, -235), (300, -260), (400, -330), (500, -340)))
  private val path = GroundLine.curved(points((122, -118), (75, -150), (32, -160)))
  private val streets = ArraySeq(
    Street.of(quayWest, StreetKind.Tertiary, name = "Quay"), Street.of(quayEast, StreetKind.Tertiary, name = "Quay"),
    Street.of(GroundLine.of(bridgeWest, bridgeEast), StreetKind.Tertiary, bridge = BridgeStructure.StoneArches),
    Street.of(churchLane, width = 5, name = "Church Lane"), Street.of(upperLane, StreetKind.LivingStreet, width = 4.5), Street.of(millLane, width = 5, name = "Mill Lane"),
    Street.of(path, StreetKind.Footway), Street.of(GroundLine.of(at(32, -160), at(-2, -164)), StreetKind.Footway, bridge = BridgeStructure.Beams), Street.of(GroundLine.of(at(-2, -164), at(-72, -170)), StreetKind.Footway),
    Street.of(GroundLine.curved(points((262, -30), (275, 30), (318, 88))), StreetKind.Track),
    Street.of(GroundLine.of(at(236, -243), at(236, -210)), StreetKind.Track))

  // ---- houses: by the lot of a fixed seed, so each run has the same
  private val lot = new Random(7)
  private val paints = ArraySeq(LinearColor(0.72, 0.62, 0.42), LinearColor(0.78, 0.74, 0.66), LinearColor(0.62, 0.32, 0.22), LinearColor(0.70, 0.48, 0.36), LinearColor(0.50, 0.58, 0.60), LinearColor(0.75, 0.55, 0.25))

  /** side by side along a street, from metre to metre of it
   *
   * @param side 1 for the right of who goes along it, -1 for the left
   * @param gap  between two of them, 0 for a row */
  private def row(street: GroundLine, from: Double, to: Double, side: Int, away: Double, levels: Int, gap: Double = 0): ArraySeq[Building] = {
    val houses = ArraySeq.newBuilder[Building]
    var along = from
    while (along < to) {
      val (width, depth) = (8 + 5 * lot.nextDouble(), 9 + 2 * lot.nextDouble())
      val (place, way) = street.at(along + width / 2)
      val shape = GroundShape.along(way, place + way.right * (side * (away + depth / 2)), length = width, width = depth)
      houses += Building.of(shape, levels = levels - (if (lot.nextInt(3) == 0) 1 else 0), kind = if (gap > 0) BuildingKind.House else BuildingKind.Apartments, roof = RoofShape.Gabled).copy(colour = paints(lot.nextInt(paints.length)))
      along += width + gap * (0.7 + 0.6 * lot.nextDouble())
    }
    houses.result()
  }

  private val church = {
    val nave = Building.of(GroundShape.rectangle(-140, -186, -112, -174), height = 15, kind = BuildingKind.Church, roof = RoofShape.Gabled, roofHeight = 7)
    val tower = Building.of(GroundShape.rectangle(-148, -183.5, -140, -176.5), height = 34, kind = BuildingKind.Church, roof = RoofShape.Pyramidal, roofHeight = 13)
    ArraySeq(nave, tower.copy(whole = nave.id, foot = nave.foot))
  }
  private def round(middle: GroundPoint, radius: Double): GroundShape = GroundShape.of(ArraySeq.tabulate(16)(i => middle + GroundPoint.ofCompass(i * Math.PI / 8) * radius))
  private val farm = ArraySeq(
    Building.of(GroundShape.rectangle(208, -208, 222, -199), levels = 2, roof = RoofShape.HalfHipped),
    Building.of(GroundShape.rectangle(246, -206, 256, -180), height = 8, kind = BuildingKind.Shed, roof = RoofShape.Gabled, roofHeight = 4).copy(material = WallMaterial.Timbered),
    Building.of(GroundShape.rectangle(208, -180, 220, -174), height = 4, kind = BuildingKind.Shed))
  private val lights = ArraySeq(
    Building.of(round(at(330, 105), 3.5), height = 24, kind = BuildingKind.Tower, roof = RoofShape.Dome, roofHeight = 3).copy(colour = LinearColor(0.8, 0.8, 0.78)),
    Building.of(round(at(124, 168), 1.6), height = 7, kind = BuildingKind.Tower, roof = RoofShape.Pyramidal, roofHeight = 1.5).copy(colour = LinearColor(0.55, 0.06, 0.04)))
  private val buildings = row(quayWest, 368, 432, side = -1, away = 5.5, levels = 4) ++ row(quayWest, 453, 505, side = -1, away = 5.5, levels = 3) ++ row(quayEast, 8, 40, side = -1, away = 5.5, levels = 3) ++
    row(churchLane, 24, 88, side = 1, away = 4.2, levels = 3) ++ row(churchLane, 24, 84, side = -1, away = 4.2, levels = 3) ++ row(churchLane, 170, 300, side = -1, away = 9, levels = 2, gap = 12) ++
    row(upperLane, 20, 260, side = 1, away = 7, levels = 2, gap = 10) ++ row(upperLane, 20, 230, side = -1, away = 8, levels = 2, gap = 14) ++
    row(millLane, 24, 150, side = 1, away = 7, levels = 2, gap = 9) ++ row(millLane, 24, 90, side = -1, away = 7, levels = 2, gap = 9) ++ church ++ farm ++ lights

  // ---- what lies between
  private val areas = ArraySeq(
    RegionArea.of(GroundShape.of(points((-150, -8), (20, -8), (20, 32), (-150, 32))), AreaKind.Square, StreetSurface.Sett),
    RegionArea.of(GroundShape.of(points((57, -8), (140, -8), (140, 32), (57, 32))), AreaKind.Square, StreetSurface.Sett),
    RegionArea.of(GroundShape.of(points((116, 30), (128, 30), (128, 110), (132, 172), (118, 176), (116, 110))), AreaKind.Pier, StreetSurface.Concrete),
    RegionArea.of(GroundShape.rectangle(-100, 30, -96, 74), AreaKind.Pier), RegionArea.of(GroundShape.rectangle(-60, 30, -56, 74), AreaKind.Pier), RegionArea.of(GroundShape.rectangle(-20, 30, -16, 66), AreaKind.Pier),
    RegionArea.of(GroundShape.rectangle(-160, -200, -92, -150), AreaKind.Cemetery),
    RegionArea.of(GroundShape.rectangle(200, -216, 262, -168), AreaKind.Industrial, StreetSurface.Gravel),
    RegionArea.of(GroundShape.of(points((270, -300), (500, -370), (500, -500), (250, -500))), AreaKind.Farmland), RegionArea.of(GroundShape.of(points((280, -240), (400, -310), (500, -320), (500, -120), (300, -110))), AreaKind.Farmland),
    RegionArea.of(GroundShape.of(points((-500, -500), (-160, -500), (-150, -330), (-500, -300))), AreaKind.Farmland),
    RegionArea.of(GroundShape.of(points((-500, -285), (-160, -310), (-180, -140), (-320, -90), (-500, -130))), AreaKind.Meadow),
    RegionArea.of(GroundShape.of(points((-500, -120), (-350, -80), (-345, 20), (-500, 60))), AreaKind.Wood), RegionArea.of(GroundShape.of(points((60, -500), (230, -500), (200, -330), (75, -260))), AreaKind.Wood),
    RegionArea.of(GroundShape.of(points((-250, 45), (-160, 14), (-152, 32), (-250, 56))), AreaKind.Sand), RegionArea.of(GroundShape.of(points((210, 50), (300, 0), (420, 20), (440, 160), (330, 205), (240, 140))), AreaKind.Meadow))
  private val rows = ArraySeq(
    RegionRow.of(GroundLine.of(at(-92, -172), at(-92, -200), at(-160, -200), at(-160, -150), at(-92, -150), at(-92, -164)), RowKind.Wall, height = 1.4, RowMaterial.Stone),
    RegionRow.of(GroundLine.of(at(232, -216), at(200, -216), at(200, -168), at(262, -168), at(262, -216), at(240, -216)), RowKind.Wall, height = 2.2, RowMaterial.Stone),
    RegionRow.of(GroundLine.of(at(-140, 10), at(10, 10)), RowKind.Trees), RegionRow.of(GroundLine.of(at(280, -245), at(400, -315), at(500, -326)), RowKind.Hedge))
  private val spots = ArraySeq.tabulate(24)(i => RegionSpot.of(at(275 + 9 * (i % 6), -205 + 9 * (i / 6)), SpotKind.Tree)) ++ ArraySeq.tabulate(8)(i => RegionSpot.of(at(-130 + 18 * i, 27), SpotKind.Bench, heading = Math.PI)) ++
    ArraySeq(RegionSpot.of(at(-60, -12), SpotKind.Crossing), RegionSpot.of(at(-120, -160), SpotKind.Tree), RegionSpot.of(at(-150, -160), SpotKind.Tree), RegionSpot.of(at(80, 12), SpotKind.Fountain))

  lazy val region: Region = Region.of("harbour", streets, buildings, areas, waters, rows, spots = spots, ground = height)

  /** from where to where one looks */
  val views: Map[String, (Pga3dPoint, Pga3dPoint)] = Map(
    "far" -> (Pga3dPoint(-420, 260, 620), Pga3dPoint(20, 0, -120)),
    "near" -> (Pga3dPoint(-20, 38, 175), Pga3dPoint(-30, 12, -60)),
    "street" -> (Pga3dPoint(-118, 3.6, 4), Pga3dPoint(20, 6, -14)),
    "bridge" -> (Pga3dPoint(62, 5, 46), Pga3dPoint(20, 5, -40)),
    "farm" -> (Pga3dPoint(290, height(at(290, -120)) + 22, -120), Pga3dPoint(225, height(at(225, -200)), -200)))
}
