package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{CellRange, LinearColor, Material}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq

/** The listings of the README, compiled and run. */
class RegionReadmeSuite extends AnyFunSuite {
  private def street(id: Long, nodes: Array[Long], points: GroundPoint*): Street = Street(id, new GroundLine(FlatArray.from(points)), nodes, StreetKind.Secondary, width = 8, lanes = 2)

  private val made: RegionCell = {
    val heights = RegionHeights.level(0)
    val quay = new GroundLine(FlatArray(GroundPoint(-100, 50), GroundPoint(600, 50)))
    val house = Building(id = 1, whole = 1, GroundShape.rectangle(20, 70, 40, 82), foot = GroundPoint(30, 76), BuildingKind.House, height = 9, levels = 2, roof = RoofShape.Gabled, roofHeight = 3)
    val cell = RegionCell(
      square = RegionCell.at(GroundPoint(0, 0)),                                // that from 0, 0 to 500, 500
      heights,
      buildings = ArraySeq(house),
      streets = ArraySeq(Street(id = 2, quay, nodes = Array(1, 2), StreetKind.Secondary, width = 8, lanes = 2)),
      footprints = ArraySeq(house.shape))
    cell
  }

  test("a village out of lists has its streets joined, a sea, and houses of one's own in a district; its ground is a model") {
    def hills(at: GroundPoint): Double = 6 + 0.02 * Math.max(-at.z, 0)
    val quay = GroundLine.curved(ArraySeq(GroundPoint(-200, 0), GroundPoint(0, 10), GroundPoint(200, 0)))
    val lane = GroundLine.of(GroundPoint(0, 10), GroundPoint(0, -200))
    val harbour = Region.of("harbour",
      streets = ArraySeq(Street.of(quay, StreetKind.Secondary), Street.of(lane, width = 5, name = "Mill Lane")),
      buildings = ArraySeq(Building.of(GroundShape.rectangle(10, -40, 24, -30), levels = 2, roof = RoofShape.Gabled), Building.of(GroundShape.rectangle(10, -70, 30, -58), height = 14, kind = BuildingKind.Church)),
      areas = ArraySeq(RegionArea.of(GroundShape.rectangle(-100, -300, -10, -100), AreaKind.Farmland)),
      waters = ArraySeq(RegionWater.of(GroundShape.rectangle(-500, 20, 500, 500), WaterKind.Sea)),
      ground = hills)

    val district = GroundShape.rectangle(0, -100, 60, 0)
    val own = ArraySeq(Building.of(GroundShape.rectangle(12, -50, 40, -20), height = 20, roof = RoofShape.Flat))
    val rebuilt = harbour.withBuildings("plan 3", own, within = district)
    val white = rebuilt.changed("white 1")(cell => cell.copy(buildings = cell.buildings.map(_.copy(colour = LinearColor.white))))

    def toy(cover: GroundCover): Material = Material(cover.toString, baseColor = cover.color)
    val sea = Material("sea", baseColor = LinearColor(0.1, 0.2, 0.3))
    given Arena = Arena.ofAuto().nn
    val surface = RegionSurface.of(harbour.cell(RegionCell.at(GroundPoint(-10, 10))))
    val model = surface.model(cover => toy(cover), water = sea)      // counted from `surface.place`

    assert(harbour.cells.cells.length == 4 && white.cells.cells.flatMap(white.cell(_).buildings).map(house => (house.height, house.colour != null)) == ArraySeq((20.0, true)))
    assert(ArraySeq("sea", "Asphalt").forall(model.root.parts.map(_.material.name).contains))
  }

  test("an invented cell has a house, whose body is closed by a roof") {
    def body(house: Building): HouseBody = {
      val outline = HouseOutline.simplified(house.shape, tolerance = 0.15)
      HouseBody.of(outline, HouseRoof(house.roof, rise = house.roofHeight, house.roofFall, overhang = 0.4), bottom = house.minHeight, eaves = house.eaves)
    }

    assert(made.buildings.map(body).forall(_.faces.exists(_.side == HouseSide.Roof)))
  }

  test("the ground is covered once, a bridge has a deck over it, and there is paint on the streets") {
    val streets = made.streets ++ ArraySeq(
      street(3, Array(3, 4), GroundPoint(250, 100), GroundPoint(250, 200)),
      street(4, Array(4, 5), GroundPoint(250, 200), GroundPoint(250, 300)).copy(isBridge = true, layer = 1),
      street(5, Array(5, 6), GroundPoint(250, 300), GroundPoint(250, 400)))
    val cells = ArraySeq(made.copy(streets = streets))
    val heights = made.heights
    var (drawn, bridges, marks) = (0, 0, 0)
    def draw(triangle: Int, use: RegionGroundKind, surface: StreetSurface): Unit = if (use != RegionGroundKind.Open && surface.ordinal >= 0) drawn += 1
    def drawBridge(over: GroundPlan, height: (Double, Double) => Double, soffit: (Double, Double) => Double): Unit = if (over.pieces.triangles > 0 && height(250, 250) > soffit(250, 250)) bridges += 1
    def paint(a: GroundPoint, b: GroundPoint, c: GroundPoint, d: GroundPoint): Unit = if ((a - c).length > 0 && (b - d).length > 0) marks += 1

    val decks = BridgeDecks.of(cells, heights)                                  // once, for all cells of a region together
    val cell = cells(0).copy(decks = decks)

    val bridgesHere = BridgeDeck.of(cell)
    val ground = GroundPlan.of(cell, decks = bridgesHere)                       // carriageways, pavements, squares, green, water: each place once
    for (t <- 0 until ground.pieces.triangles; region = ground.pieces.regions(t)) draw(t, ground.uses(region), ground.surfaces(region))
    for (deck <- bridgesHere; over = GroundPlan.of(deck, isCoarse = false)) drawBridge(over, deck.height, deck.soffit)
    for (mark <- RoadMarks.of(cell, cell.streets, PaintCustom(isLeftHand = false, hasYellow = false))) paint(mark.a, mark.b, mark.c, mark.d)

    assert(drawn == ground.pieces.triangles && bridges == 1 && marks > 20)
  }

  test("a wheel is told of the street under it, a car is pushed out of a house, and a shot meets its wall") {
    val region = new RegionOfCells("made", CellRange(0, 0, 0, 0, RegionCell.side), made.heights)(_ => made)
    val executor: Executor = _.run()
    val (wheel, car, eye, way) = (Pga3dPoint(100, 0.3, 50), Pga3dPoint(30, 0.5, 69.5), Pga3dPoint(30, 1.7, 52), Pga3dVector(0, 0, 1))
    val ground = new RegionGround(region, executor)
    ground.await(0, 0, radius = 200)                                            // before anybody stands on it

    val under = new RegionPoint                                                 // one for all wheels of a thread
    ground.floorAt(wheel.x, wheel.y, wheel.z, under)                            // the street, the kerb, the bridge or the field under it
    val gap = wheel.y - under.height
    val free = ground.push(car, radius = 0.95)                                  // out of houses, rails of bridges, posts; `car` itself if nothing is there
    val far = ground.hit(eye, way, within = 100)                                // a shot, a camera that shall not go through a wall

    assert(under.kind == RegionGroundKind.Roadway && Math.abs(gap - 0.3) < 0.2)
    assert(Math.abs(free.z - 69.05) < 1e-9 && Math.abs(far - 18) < 1e-3)
  }
}
