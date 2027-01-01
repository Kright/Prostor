package me.kright.prostor.nature

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{AppEye, AppQuality, AppSettings, HeadlessRun, ProstorApp}
import me.kright.prostor.model.*
import me.kright.prostor.sky.{Clouds, CloudsDetail, EarthSky, SkyClock}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

class NatureReadmeSuite extends NatureTests {
  cardTest("an island") { card =>
    Using.resource(new ProstorApp("Island", 320, 180, new HeadlessRun(frames = 3), types = Nature.types, card = sameAs(card), cache = null)) { app =>
      playIsland(app)
      assert(app.pick(160, 170).nonEmpty)
    }
  }

  cardTest("other settings, all at once and of one part") { card =>
    Using.resource(new ProstorApp("Island", 320, 180, new HeadlessRun(frames = 3), types = Nature.types, card = sameAs(card), cache = null)) { app =>
      val nature = new Nature(app, land)
      nature.wind.x = 8
      nature.look = nature.look.copy(grass = GrassLook.none, water = WaterLook(foam = 0.5))
      nature.woods.look = WoodsLook(end = 2000)
      assert(app.nextFrame())
      nature.follow(app.look(over(land, 205, 300, up = 2).pose))
      assert(nature.look.woods.end == 2000 && nature.look.water.foam == 0.5)
    }
  }

  cardTest("a walk in a birch wood, a flight over ten kilometres") { card =>
    def isDrawn(app: ProstorApp, nature: Nature, x: Double, z: Double): Boolean = {
      val view = app.look(over(nature.land, x, z, up = 5).pose)
      nature.follow(view)
      app.draw(view)
      app.pick(160, 175).nonEmpty
    }

    def inApp(body: ProstorApp => Unit): Unit =
      Using.resource(new ProstorApp("Land", 320, 180, new HeadlessRun(frames = 3), types = Nature.types, card = sameAs(card), cache = null))(body)

    inApp { app =>
      val birches = Land(Lands.hills(high = 30, seed = 3), cover = (x, z) => if (Math.hypot(x, z) < 15) 0 else 0.9)
        .withRoads(Road.path(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(40, 0, 60), Pga3dPoint(30, 0, 160))))
      val nature = new Nature(app, birches, NatureLook(grass = GrassLook(tall = 0.3), woods = WoodsLook(kinds = ArraySeq(PlantKind.birch -> 3.0, PlantKind.bush -> 1.0))))
      var walker = Pga3dPoint(40, birches.height(40, 0) + 1.7, 0)
      walker = nature.woods.push(walker, radius = 0.3)
      assert(app.nextFrame() && isDrawn(app, nature, walker.x, walker.z))
    }

    inApp { app =>
      val range = Land(Lands.level(Lands.island(half = 5000, high = 550, seed = 1), x = 0, z = 0, radius = 700, height = 40), water = 0)
        .withRoads(Road.asphalt(Array(Pga3dPoint(0, 0, -600), Pga3dPoint(0, 0, 600)), width = 30, lines = false))
      val nature = new Nature(app, range, NatureLook(grass = GrassLook.none), new Wind(app, x = 6))
      val plane = Pga3dPoint(0, 39, 0)
      val isCrash = plane.y < range.surface(plane.x, plane.z)
      assert(isCrash && app.nextFrame() && isDrawn(app, nature, 0, 0))
    }
  }

  /** compiled only: `plain` is drawn by the test after it */
  def playOnWeakCard(): Nature = {
    val sky = new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = 10), clouds = Clouds(cover = 0.25), detail = CloudsDetail.light)
    val app = new ProstorApp("Island", 1280, 800, environment = sky, types = Nature.types, startWith = _.nearest(AppQuality.Light.of(AppSettings()).copy(scale = 1)))
    val nature = new Nature(app, land, NatureLook.plain)
    nature
  }

  cardTest("an island on a weak card") { card =>
    val sky = new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = 10), clouds = Clouds(cover = 0.25), detail = CloudsDetail.light)
    val run = new HeadlessRun(frames = 3)
    Using.resource(new ProstorApp("Island", 320, 200, run, environment = sky, types = Nature.types, startWith = _.nearest(AppQuality.Light.of(AppSettings())), card = sameAs(card), cache = null)) { app =>
      val nature = new Nature(app, land, NatureLook.plain)
      while (app.nextFrame()) {
        val view = app.look(over(land, 205, 300, up = 2).pose)
        nature.follow(view)
        app.draw(view)
      }
      assert(nature.isReady && app.settings.lodPixels == 2 && app.pick(app.width * 0.5, app.height * 0.95).nonEmpty)
    }
  }

  cardTest("a meadow") { card =>
    withGround(card, land, types = Grass.types) { (app, ground) =>
      val grass = new Grass(app, ground.windows, new Wind(app))
      val wheels = FlatArray.from(ArraySeq(Pga3dPoint(200, land.height(200, 300), 300)))
      for (_ <- 0 until 5) {
        assert(app.nextFrame())
        val view = app.look(over(land, 205, 300, up = 1.7, yaw = -1.6).pose)
        ground.follow(view)
        grass.press(wheels, radius = 0.4)
        grass.follow(view)
        app.draw(view)
      }
      assert((200 until 360 by 5).exists(y => app.pick(320, y).exists(_.node.name == "grass")))
    }
  }

  test("asking the land") {
    val wheel = land.roadLines(0).point(300)
    val camera = new FlyingCamera(Pga3dPoint(205, land.height(205, 300) + 2, 300), pitch = -0.3)
    val point = new LandPoint
    land.at(wheel.x, wheel.z, point)
    val grip = point.kind match {
      case GroundKind.Asphalt => 1.0
      case GroundKind.Sand | GroundKind.Snow => 0.4
      case _ => 0.7
    }
    val isSteep = point.normal.y < 0.8
    val far = land.hit(camera.position, camera.forward, within = 500)

    assert(point.kind == GroundKind.Dirt && grip == 0.7 && !isSteep && far > 1 && far < 60)
    assert(Land((x, z) => 10 * Math.sin(x / 50)).height(25 * Math.PI, 7) == 10)
    val hills = HeightMap.around(half = 3200, cell = 10)((x, z) => 40 * Math.sin(x / 300) * Math.sin(z / 200))
    assert(Land.of(hills, water = -10).height(100, 100) == hills.height(100, 100))
  }

  test("plots of a land") {
    val hills = Land(Lands.hills(high = 40, seed = 5))
    val outline = Array.tabulate(48)(i => Pga3dPoint(300 + 80 * Math.cos(i * Math.PI / 24), 0, 80 * Math.sin(i * Math.PI / 24)))
    val apron = Plot.rectangle(-60, 200, 60, 320)
    val quarry = new Plot(outline, height = (x, z) => 20 - 0.3 * Math.max(0, 80 - Math.hypot(x - 300, z)))
    val site = hills.withPlots(apron, quarry)
    assert(site.height(0, 250) == hills.height(0, 250) && site.height(300, 0) == -4 && site.heightAround(300, 0) == hills.height(300, 0))
    assert(apron.border(0).length == 480 && apron.fromBorder(0, 210) == -10)
  }

  test("a road over hills, a track with tilt, a runway") {
    val valley = Land(Lands.hills(high = 40, seed = 5)).withRoads(Road.dirt(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(90, 0, 40), Pga3dPoint(200, 0, 0))))
    assert(valley.roadLines(0).length > 200)
    val bends = Array(Pga3dPoint(-200, 0, 0), Pga3dPoint(-60, 0, 0), Pga3dPoint(40, 0, 60), Pga3dPoint(60, 0, 200))
    val track = Land(Lands.hills(high = 40, seed = 5)).withRoads(Road.asphalt(bends, width = 12, tilt = RoadTilt.forSpeed(45, most = 0.2)))
    assert(track.roadLines(0).tilt(200) > 0.19 && track.roadLines(0).radius(200) < 0)

    val field = Land(Lands.level(Lands.hills(high = 80, seed = 3), x = 0, z = 0, radius = 700, height = 40)).withRoads(Road.asphalt(Array(Pga3dPoint(0, 0, -600), Pga3dPoint(0, 0, 600)), width = 45, lines = false))
    val point = new LandPoint
    field.at(22, 0, point)
    assert(point.kind == GroundKind.Asphalt && Math.abs(point.height - 40) < 0.1)
  }

  cardTest("lanterns, a rail, a kerb and a car on a road, a fence") { card =>
    val bends = Array(Pga3dPoint(-200, 0, 0), Pga3dPoint(-60, 0, 0), Pga3dPoint(40, 0, 60), Pga3dPoint(60, 0, 200))
    val track = Land(Lands.hills(high = 40, seed = 5)).withRoads(Road.asphalt(bends, width = 12, tilt = RoadTilt.forSpeed(45, most = 0.2)))
    val steel = Material("steel", roughness = 0.4, metallic = 1)
    val redAndWhite = Material("kerb")
    given Arena = Arena.global
    val lantern = Model(SolidMesh.box("lantern", -0.1, 0, -0.1, 0.1, 6, 0.1), steel)
    val post = Model(SolidMesh.box("post", -0.05, 0, -0.05, 0.05, 0.7, 0.05), steel)
    withGround(card, track) { (app, _) =>
      val car = app.build("car")(Model(SolidMesh.box("car", -0.9, 0, -2, 0.9, 1.4, 2), steel))
      val road = track.roadLines(0)
      app.build("lantern", road.places(every = 30, aside = 7))(lantern)
      app.build("lantern", road.places(every = 30, aside = -7, yaw = Math.PI))(lantern)
      app.build("rail")(road.swept("rail", steel, from = 120, to = 260, aside = 6.9)(RoadOutline.rail*))
      app.build("post", road.places(every = 4, from = 120, to = 260, aside = 6.9))(post)
      app.build("kerb")(road.swept("kerb", redAndWhite, from = 120, to = 260, aside = -6)(RoadOutline.kerb*))
      app.scene.move(car.root, road.place(along = 20, aside = 2))
      assert(app.nextFrame() && road.places(every = 4, from = 120, to = 260, aside = 6.9).size == 36)
    }
  }

  cardTest("a bridge over a stream") { card =>
    val road = Road.asphalt(Array(Pga3dPoint(0, 0, 0), Pga3dPoint(270, 0, 0)), bridges = ArraySeq(Bridge(Pga3dPoint(115, 0, 0), Pga3dPoint(155, 0, 0))))
    val stream = Land((x, _) => -8 * Math.exp(-(x - 135) * (x - 135) / 60)).withRoads(road)
    Using.resource(new ProstorApp("Bridge", 320, 180, new HeadlessRun(frames = 3), types = Ground.types ++ Roads.types, card = sameAs(card), cache = null)) { app =>
      val ground = new Ground(app, stream)
      new Roads(app, ground)
      assert(app.nextFrame())
    }
    val wheel = Pga3dPoint(135, 0.3, 0)
    val under = stream.floor(wheel.x, wheel.y, wheel.z)
    assert(Math.abs(under) < 0.4 && stream.height(wheel.x, wheel.z) < -7.5)
    val walker = Pga3dPoint(135, 0.9, 3.9)
    val place = stream.push(walker, radius = 0.3)
    assert(place.z < 3.8 && place.z > 3.4)
  }

  cardTest("its look, and a picture of one's own") { card =>
    withGround(card, land) { (app, ground) =>
      ground.look = GroundLook(grass = LinearColor(0.09, 0.08, 0.03), snow = LinearColor(0.7, 0.75, 0.8))
      turn(app, ground, over(land, 205, 300, up = 2))
      assert(ground.isReady)
      ground.close()

      val granite = new Texture(RawImage("granite", 4, 4)((_, _) => 0x8080_6680)(using Arena.global), Wrap.Repeat, Wrap.Repeat, smooth = true)
      val stony = new Ground(app, land, pictures = Ground.pictures.copy(rock = granite))
      turn(app, stony, over(land, 205, 300, up = 2))
      assert(stony.isReady)
    }
  }

  cardTest("a birch wood with a clearing, a walk, a crash, another look, tents") { card =>
    val birches = Land(Lands.hills(high = 30, seed = 3), cover = (x, z) => if (Math.hypot(x, z) < 15) 0 else 0.9)
    withGround(card, birches, types = Woods.types) { (app, _) =>
      val woods = new Woods(app, birches, WoodsLook(kinds = ArraySeq(PlantKind.birch -> 3.0, PlantKind.bush -> 1.0)))
      var walker = Pga3dPoint(40, birches.height(40, 0) + 1.7, 0)
      walker = woods.push(walker)
      val plane = Pga3dPoint(80, birches.height(80, 0) + 5, 0)
      var isCrash = false
      woods.near(plane.x, plane.z, radius = 8)(tree => if (plane.y < tree.place.y + tree.height) isCrash = true)
      val onServer = new WoodsPlan(birches, woods.look)
      val drawn, found = ArrayBuffer.empty[(Pga3dPoint, PlantKind)]
      woods.near(80, 0, radius = 60)(tree => drawn += ((tree.place, tree.kind)))
      onServer.near(80, 0, radius = 60)(tree => found += ((tree.place, tree.kind)))
      assert(isCrash && drawn.size > 50 && drawn == found)
      val beech = PlantKind.oak.copy(name = "beech", height = 20, leafColor = LinearColor(0.060, 0.102, 0.028), barkColor = LinearColor(0.16, 0.15, 0.14))
      val hill = WoodsLook(kinds = ArraySeq(beech -> 3.0, PlantKind.oak -> 1.0, PlantKind.pine -> 1.0, PlantKind.spruce -> 2.0),
        shareAt = (kind, x, z, at) =>
          if (kind == PlantKind.pine) smoothStep(150, 50, Math.hypot(x - 400, z))
          else if (kind == PlantKind.spruce) smoothStep(100, 160, at.height)
          else smoothStep(160, 100, at.height),
        tallAt = (kind, x, z, at) => 1.1 - 0.5 * smoothStep(150, 250, at.height))
      var beeches, pines = 0
      new WoodsPlan(birches, hill).near(400, 0, radius = 200)(tree => if (tree.kind == beech) beeches += 1 else if (tree.kind == PlantKind.pine) pines += 1)
      assert(beeches > 500 && pines > 50)
      woods.look = WoodsLook.belts(foot = 0, top = 285, water = 0)
      woods.look = woods.look.copy(spacing = 9)
      val box = Pga3dAABB(Pga3dPoint(-15, 0, -15), Pga3dPoint(15, 0, 15))
      val camp = Scatter(birches, spacing = 6, seed = 4)(box)(point => if (point.cover == 0) 0.5 else 0)
      app.build("tents", camp)(Model(SolidMesh.box("tent", -1, 0, -1, 1, 1.5, 1), Material("canvas")))
      assert(camp.size > 2 && app.nextFrame())
    }
  }
}


val land: Land = Land(Lands.island(half = 2500, high = 300, seed = 7), water = 0)
  .withRoads(Road.dirt(Array(Pga3dPoint(230, 0, 268), Pga3dPoint(0, 0, 262), Pga3dPoint(-250, 0, 600), Pga3dPoint(-745, 0, 160), Pga3dPoint(60, 0, -430), Pga3dPoint(730, 0, 20)), isClosed = true))

@main def island(options: String*): Unit =
  Using.resource(new ProstorApp("Island", 1280, 720, HeadlessRun.of(options), types = Nature.types))(playIsland)

def playIsland(app: ProstorApp): Unit = {
  val eye = new AppEye(app)
  val nature = new Nature(app, land)
  val camera = new FlyingCamera(Pga3dPoint(205, land.height(205, 300) + 2, 300), yaw = -1.6)
  while (app.nextFrame()) {
    eye.follow()
    camera.fly(app.input, app.dt)
    val view = app.look(camera.pose)
    nature.follow(view)
    app.draw(view)
  }
}
