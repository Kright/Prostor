package me.kright.prostor.scenery

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.{ExampleTests, HeadlessRun, ProstorApp}
import me.kright.prostor.importer.TestFolders
import me.kright.prostor.model.{LinearColor, Placement, WorldCell}
import me.kright.prostor.region.*
import me.kright.prostor.scene.{MaterialType, SceneMaterial, SceneNode, SceneParameters}
import me.kright.prostor.scenery.houses.HouseMaterial
import me.kright.prostor.scenery.streets.{RiverLife, StreetMaterials}
import me.kright.prostor.vulkan.VulkanPhysicalDevice

import java.nio.file.Files
import scala.collection.immutable.ArraySeq
import scala.util.Using

class LayerSuite extends ExampleTests {
  private val folder = Files.createTempDirectory("prostor-layers").nn
  private val region = SketchedRegion.withAll

  override def afterAll(): Unit = try super.afterAll() finally TestFolders.delete(folder)

  private def appOf(card: VulkanPhysicalDevice): ProstorApp =
    new ProstorApp("test", 320, 180, new HeadlessRun(100_000), types = Scenery.types, card = sameAs(card), cache = folder, sceneLimits = Scenery.limits)

  /** all worlds in each frame, until they have all that they want */
  private def settle(app: ProstorApp, eye: Pga3dPoint, worlds: Scenery*): Unit = {
    val until = System.nanoTime + 120_000_000_000L
    def frame(): Unit = {
      assert(app.nextFrame())
      val view = app.look(Placement.looking(eye, Pga3dPoint(0, 0, 0)).pose)
      worlds.foreach { world =>
        world.hour = 22
        world.follow(view)
      }
      app.draw(view)
    }
    frame()
    while (!worlds.forall(_.isSettled) && System.nanoTime < until) frame()
    assert(worlds.forall(_.isSettled))
    frame()
  }

  private def lifeOf[T](world: Scenery)(of: PartialFunction[SceneryLife | Null, T]): T = world.lives.collectFirst(of).get

  /** the parameters of all that stands in a world with this type */
  private def told[P](world: Scenery, of: MaterialType[P]): Set[P] = {
    def below(node: SceneNode): ArraySeq[SceneMaterial] = node.parts.flatMap(_.model.materials) ++ node.children.flatMap(below)
    world.cells.squares.flatMap(_.nodes).flatMap(below).filter(_.materialType eq of).map(_.parameters.asInstanceOf[SceneParameters[P]].value).toSet
  }

  cardTest("of two regions in one app, and of one after another, each has the lamps, the wind and the water of its own") { card =>
    Using.resource(appOf(card)) { app =>
      val eye = Pga3dPoint(0, 60, 300)
      val other = new RegionOfCells("another", region.cells, region.heights, region.middle)(region.cell)
      val (first, second) = (new Scenery(app, region), new Scenery(app, other))
      settle(app, eye, first, second)
      for (world <- ArraySeq(first, second)) {
        val lamps = lifeOf(world) { case life: HouseLamps => life }
        val river = lifeOf(world) { case life: RiverLife => life }
        assert(told(world, HouseMaterial.materialType).map(_.light) == Set(lamps.address))
        assert(told(world, StreetMaterials.waterType).filter(_.moves == 1).map(_.wind) == Set(river.wind.address))
      }
      assert(!app.scene.mirrors.level.height.isNaN)
      first.close()
      settle(app, eye, second)
      assert(!app.scene.mirrors.level.height.isNaN)
      second.close()
      assert(app.scene.mirrors.level.height.isNaN)
      Using.resource(new Scenery(app, region))(settle(app, eye, _))
    }
  }

  cardTest("a level mirror that the program has put somewhere stays where no water is near") { card =>
    Using.resource(appOf(card)) { app =>
      app.scene.mirrors.level.height = 3
      Using.resource(new Scenery(app, region))(settle(app, Pga3dPoint(0, 5000, 300), _))
      assert(app.scene.mirrors.level.height == 3)
    }
  }

  cardTest("an app that does not know the materials of a layer is refused, and is told what is missing") { card =>
    Using.resource(new ProstorApp("test", 64, 36, new HeadlessRun(1), types = HouseLayer.types, card = sameAs(card), cache = null, sceneLimits = Scenery.limits)) { app =>
      val why = intercept[IllegalArgumentException](new Scenery(app, region, ArraySeq(new HouseLayer, new GroundLayer(region)))).getMessage.nn
      assert(why.contains("city ground") && why.contains("GroundLayer") && why.contains("Scenery.types"))
    }
  }

  test("a look of houses of one's own is seen from afar too, and is kept apart from the usual one") {
    val cell = region.cell(WorldCell(0, 0, RegionCell.side))
    val (usual, black) = (new HouseLayer, new HouseLayer("black")((_, look) => look.copy(wall = LinearColor.black)))
    assert(usual.key != black.key)
    def made(layer: SceneryLayer): String = LayerHash.of(layer, cell, CellDetail.Far)
    assert(made(usual) == made(new HouseLayer("the same")((_, look) => look)) && made(usual) != made(black))
  }

  test("trunks, posts and what stands on the ground are solid, and nothing of who drives is kept") {
    val cells = region.cells.cells.map(region.cell)
    val solids = cells.flatMap(new GreenLayer(region).solids(_))
    assert(solids.forall(solid => solid.radius > 0.02 && solid.radius < 2 && solid.height > 0.3))
    assert(solids.exists(_.height > 3) && solids.exists(_.height < 2))
    val ground = new RegionGround(region, executor = null)
    for (solid <- solids) assert(Math.abs(solid.foot.y - ground.floor(solid.foot.x, solid.foot.y, solid.foot.z)) < 1, solid)
    assert(new TrafficLayer(region).key.isEmpty)
  }
}
