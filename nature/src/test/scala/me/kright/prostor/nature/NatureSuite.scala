package me.kright.prostor.nature

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{AppSettings, HeadlessRun, ProstorApp}
import me.kright.prostor.model.LinearColor
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}

import scala.collection.immutable.ArraySeq
import scala.util.Using

class NatureSuite extends NatureTests {
  private val land = Land((x, z) => 6 + 5 * Math.sin(x / 40) - 0.02 * z, water = 0, cover = (x, _) => if (x > 20) 0.8 else 0)
  private val camera = new FlyingCamera(Pga3dPoint(0, land.height(0, 0) + 3, 0), yaw = 0.5, pitch = -0.15)
  private val woods = WoodsLook(kinds = ArraySeq(PlantKind.birch -> 1.0), end = 200)
  private val look = NatureLook(woods = woods, stones = StonesLook(end = 100))

  private def withLight(card: VulkanPhysicalDevice)(body: ProstorApp => Unit): Unit = {
    val sky = new PlainEnvironment(Radiance(2000, 2500, 4000), Radiance(2000, 2500, 4000), DirectionalLight(Pga3dVector(0.3, 0.8, 0.2).normalizedByNorm, Illuminance(60_000, 60_000, 60_000)))
    Using.resource(new ProstorApp("test", 640, 360, new HeadlessRun(Int.MaxValue), environment = sky, types = Nature.types, startWith = _.nearest(AppSettings(border = 0)),
      validation = VulkanValidation.Core, card = sameAs(card), cache = null))(body)
  }

  private def turn(app: ProstorApp)(follow: Viewpoint => Unit): Unit = {
    assert(app.nextFrame())
    val view = app.look(camera.pose)
    follow(view)
    app.draw(view)
  }

  private def picture(card: VulkanPhysicalDevice)(make: ProstorApp => Viewpoint => Unit): HdrTestPixels = {
    var found: HdrTestPixels | Null = null
    withLight(card) { app =>
      val follow = make(app)
      for (_ <- 0 until 12) turn(app)(follow)
      found = light(app)
    }
    found.nn
  }

  cardTest("one call draws what its parts draw that are made one by one, to the bit") { card =>
    val whole = picture(card)(app => new Nature(app, land, look).follow)
    val parts = picture(card) { app =>
      val ground = new Ground(app, land)
      new Roads(app, ground)
      val wind = new Wind(app)
      val grass = new Grass(app, ground.windows, wind)
      val trees = new Woods(app, land, woods, wind, ground.windows)
      val stones = new Stones(app, land, look.stones, ground.windows)
      val water = new Water(app, ground.windows, wind)
      view => {
        ground.follow(view)
        grass.follow(view)
        trees.follow(view)
        stones.follow(view)
        water.follow(view)
      }
    }
    assert(java.util.Arrays.equals(whole.stored, parts.stored))
  }

  cardTest("a bridge stands without a word more, and is there again with another asphalt") { card =>
    val gorge = Land((x, _) => -12 * Math.exp(-x * x / 200), cover = (_, _) => 0)
      .withRoads(Road.asphalt(Array(Pga3dPoint(-150, 0, 0), Pga3dPoint(150, 0, 0)), bridges = ArraySeq(Bridge(Pga3dPoint(-35, 0, 0), Pga3dPoint(35, 0, 0)))))
    val above = new FlyingCamera(Pga3dPoint(0, 30, 0), pitch = -0.5 * Math.PI)
    withLight(card) { app =>
      val nature = new Nature(app, gorge, NatureLook(grass = GrassLook.none))
      def heightSeen(): Double = {
        for (_ <- 0 until 12) {
          assert(app.nextFrame())
          val view = app.look(above.pose)
          nature.follow(view)
          app.draw(view)
        }
        app.pixel(320, 180).place.nn.y
      }
      assert(Math.abs(heightSeen() - gorge.floor(0, 1, 0)) < 0.05 && gorge.height(0, 0) < -11)
      val first = nature.roads
      nature.look = nature.look.copy(ground = GroundLook(asphalt = LinearColor(0.2, 0.05, 0.05)))
      assert(Math.abs(heightSeen() - gorge.floor(0, 1, 0)) < 0.05 && (nature.roads ne first) && nature.isReady)
    }
  }

  cardTest("without grass, woods, stones and water it is the ground alone, to the bit") { card =>
    val bare = NatureLook(grass = GrassLook.none, woods = WoodsLook.none, stones = StonesLook.none, water = WaterLook.none)
    val ground = picture(card) { app =>
      val ground = new Ground(app, land)
      ground.follow
    }
    assert(java.util.Arrays.equals(picture(card)(app => new Nature(app, land, bare).follow).stored, ground.stored))
  }

  cardTest("a look that is changed between two frames is what it would have been from the start, and its parts tell of it") { card =>
    val autumn = GroundLook(grass = LinearColor(0.15, 0.06, 0.01), rock = LinearColor(0.3, 0.1, 0.1), sand = LinearColor(0.1, 0.1, 0.4))
    val other = NatureLook(autumn, GrassLook(end = 40, flowers = 0), WoodsLook.none, StonesLook(density = 2, end = 100, seed = 9), WaterLook(foam = 0))
    def still(app: ProstorApp): Wind = new Wind(app, x = 0, z = 0, pace = 0)
    val from = picture(card)(app => new Nature(app, land, other, still(app)).follow)
    withLight(card) { app =>
      val nature = new Nature(app, land, look, still(app))
      while (!nature.isReady) turn(app)(nature.follow)
      nature.look = other
      assert(nature.look == other && nature.grass.look.end == 40)
      var stones = 0
      nature.stones.near(0, 0, radius = 60)(_ => stones += 1)
      for (_ <- 0 until 12) turn(app)(nature.follow)
      assert(nature.isReady && stones > 0)
      val now = light(app)
      val others = now.all.count((x, y) => Math.abs(now.nits(x, y).g / from.nits(x, y).g - 1) > 0.02)
      assert(others == 0, "pixels differ by more than the steps of the picture, whose exposure is another")
    }
  }

  cardTest("grass, stones and the bottom have the colours of the ground, unless their look says others") { card =>
    val red = LinearColor(0.3, 0, 0)
    val painted = GroundLook(red, red, red, red, red, red, red, red, red)
    withLight(card) { app =>
      val nature = new Nature(app, land, NatureLook(ground = painted, grass = GrassLook(flowers = 0), woods = WoodsLook.none, stones = StonesLook(density = 3, end = 100, moss = red), water = WaterLook.none))
      while (!nature.isReady) turn(app)(nature.follow)
      def greenest(): Double = {
        val pixels = light(app)
        pixels.all.filter((_, y) => y > 250).map((x, y) => pixels.nits(x, y).g / pixels.nits(x, y).r).max
      }
      val before = greenest()
      nature.grass.look = GrassLook(flowers = 0, green = LinearColor(0, 0.3, 0), dry = LinearColor(0, 0.3, 0))
      turn(app)(nature.follow)
      val after = greenest()
      info(f"green by red $before%.3f, with grass of another colour $after%.3f")
      assert(before < 0.5 && after > 2 * before)
    }
  }
}
