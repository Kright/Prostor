package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.model.{LinearColor, Material, Model, Placement, SolidMesh}
import me.kright.prostor.nature.water.{WaterMesh, WaterSight, WaterWaves}
import me.kright.prostor.view.HdrTestPixels
import me.kright.prostor.vulkan.VulkanPhysicalDevice

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** under a sky that is blue all around */
class WaterSuite extends NatureTests {
  private val deep = Land((_, _) => -40, water = 0, cover = (_, _) => 0)
  private val beach = Land((x, _) => -0.05 * x, water = 0, cover = (_, _) => 0)
  private val white = WaterLook(deep = LinearColor(0.01, 0.01, 0.01), shallow = LinearColor(0.8, 0.8, 0.8), sand = LinearColor(0.8, 0.8, 0.8), foam = 0)

  private def withWater(card: VulkanPhysicalDevice, land: Land, look: WaterLook, blows: Double = 0)(body: (ProstorApp, Water, FlyingCamera => Unit) => Unit): Unit =
    withGround(card, land, types = Water.types) { (app, ground) =>
      val water = new Water(app, ground.windows, new Wind(app, x = blows, z = 0), look)
      body(app, water, camera => {
        assert(app.nextFrame())
        val view = app.look(camera.pose)
        ground.follow(view)
        water.follow(view)
        app.draw(view)
      })
    }

  /** after some frames, of which the first ones load */
  private def shown(card: VulkanPhysicalDevice, land: Land, look: WaterLook, camera: FlyingCamera, blows: Double = 0)(prepare: ProstorApp => Unit = _ => ()): HdrTestPixels = {
    var pixels: HdrTestPixels | Null = null
    withWater(card, land, look, blows) { (app, water, turn) =>
      prepare(app)
      for (_ <- 0 until 5) turn(camera)
      assert(water.isReady)
      pixels = light(app)
    }
    pixels.nn
  }

  private def meanOf(pixels: HdrTestPixels): Double = pixels.all.map((x, y) => pixels.nits(x, y).b).sum / pixels.all.size

  cardTest("still water shows a wall upside down, as bright as Fresnel says, and only the sky if its look says so") { card =>
    val camera = new FlyingCamera(Pga3dPoint(0, 2, 0), yaw = 0, pitch = -0.15)
    def prepare(app: ProstorApp): Unit = {
      app.build("wall", Placement.at(0, 3, 12))(Model(SolidMesh.box("wall", -3, -3, -0.5, 3, 3, 0.5), Material("wall", baseColor = LinearColor.black, emission = LinearColor(1000, 0, 0))))
    }

    var place = (0, 0)
    val look = WaterLook(foam = 0)
    val sky = shown(card, deep, look.copy(mirror = 0), camera) { app =>
      prepare(app)
      val seen = app.look(camera.pose).onDisplay(Pga3dPoint(0, -2, 11.5)).nn
      place = ((seen.x * app.width).toInt, (seen.y * app.height).toInt)
    }
    val world = shown(card, deep, look, camera)(prepare)
    val (inSky, inWorld) = (sky.nits(place(0), place(1)), world.nits(place(0), place(1)))
    // the way down is 4 m in 11.5
    val cosine = 4 / Math.hypot(4, 11.5)
    val fresnel = 0.04 + 0.96 * Math.pow(1 - cosine, 5)
    info(s"$inWorld, of the sky alone $inSky; $fresnel")
    assert(inSky.r < 1 && Math.abs(inWorld.r / (1000 * fresnel) - 1) < 0.15)
    assert(inWorld.b < 0.5 * inSky.b, "where the wall is there is no sky")
  }

  cardTest("a shallow is lighter than the deep, and foam lies along the shore alone") { card =>
    val over = (x: Double) => new FlyingCamera(Pga3dPoint(x, 12, 0), yaw = 0, pitch = -0.5 * Math.PI)
    val (shallow, depths) = (meanOf(shown(card, beach, white, over(40))()), meanOf(shown(card, beach, white, over(600))()))
    info(f"$shallow%.1f and $depths%.1f")
    assert(shallow > 3 * depths)
    val dark = white.copy(shallow = LinearColor.black, sand = LinearColor.black, deep = LinearColor.black)
    val foamy = dark.copy(foam = 1)
    val atShore = meanOf(shown(card, beach, foamy, over(8), blows = 6)()) - meanOf(shown(card, beach, dark, over(8), blows = 6)())
    val far = meanOf(shown(card, beach, foamy, over(200), blows = 6)()) - meanOf(shown(card, beach, dark, over(200), blows = 6)())
    info(f"foam gives $atShore%.1f at the shore, $far%.3f far from it")
    assert(atShore > 20 && Math.abs(far) < 0.01)
  }

  cardTest("a look of none leaves the picture as it is without water, to the bit, and so does a land without water") { card =>
    val camera = new FlyingCamera(Pga3dPoint(0, 8, 0), yaw = 0.3, pitch = -0.4)
    def without(land: Land): Array[Byte] = {
      var found = Array.empty[Byte]
      withGround(card, land) { (app, ground) =>
        for (_ <- 0 until 5) turn(app, ground, camera)
        found = light(app).stored
      }
      found
    }

    assert(java.util.Arrays.equals(shown(card, beach, WaterLook.none, camera)().stored, without(beach)))
    val dry = Land((x, _) => -0.05 * x, cover = (_, _) => 0)
    assert(java.util.Arrays.equals(shown(card, dry, WaterLook(), camera)().stored, without(dry)))
  }

  cardTest("the world is drawn for the mirror while water is in sight, and not behind a hill") { card =>
    val hill = Land((_, z) => if (z > 30 && z < 60) 40 else if (z <= 30) 5 else -10, water = 0, cover = (_, _) => 0)
    withWater(card, hill, WaterLook()) { (app, _, turn) =>
      def isDrawn: Boolean = !app.scene.mirrors.level.height.isNaN
      for (_ <- 0 until 20) turn(new FlyingCamera(Pga3dPoint(0, 7, 0), yaw = 0, pitch = -0.1))
      assert(!isDrawn)
      for (_ <- 0 until 20) turn(new FlyingCamera(Pga3dPoint(0, 70, 0), yaw = 0, pitch = -0.3))
      assert(isDrawn)
    }
  }

  test("the mesh covers the horizon of the sky and hardly more, from a beach and from an airliner") {
    Using.resource(Arena.ofShared().nn) { arena =>
      val mesh = WaterMesh()(using arena)
      val places = ArraySeq.tabulate(mesh.positions.size)(mesh.positions(_)).filter(_.x > 1)
      for (up <- ArraySeq(2.0, 300.0, 10_000.0)) {
        val highest = places.map(place => (place.y - up) / Math.hypot(place.x, place.z)).max
        val horizon = -Math.sqrt(2 * up / 6_371_000)
        assert(highest > horizon && highest < horizon + Math.toRadians(0.1), f"$up%.0f m: $highest%.5f and $horizon%.5f")
      }
    }
  }

  private def slopeAt(waves: WaterWaves, x: Double, z: Double): (Double, Double) = {
    var (alongX, alongZ) = (0.0, 0.0)
    for (i <- 0 until waves.count) {
      val (kx, kz) = (waves.floats(4 * i), waves.floats(4 * i + 1))
      val slope = waves.floats(4 * i + 3) * Math.cos(kx * x + kz * z + waves.floats(4 * i + 2))
      alongX += kx * slope
      alongZ += kz * slope
    }
    (alongX, alongZ)
  }

  test("waves stay where they are when their anchor goes with the eye") {
    val waves = new WaterWaves
    waves.follow(4, 1, longest = 45, seconds = 1000, anchorX = 5000, anchorZ = -3000)
    val before = slopeAt(waves, 7.3, 2.1)
    waves.follow(4, 1, longest = 45, seconds = 1000, anchorX = 5040, anchorZ = -3017)
    val after = slopeAt(waves, 7.3 - 40, 2.1 + 17)
    assert(Math.abs(before(0) - after(0)) < 1e-3 && Math.abs(before(1) - after(1)) < 1e-3, s"$before, $after")
  }

  test("a wind raises waves that go with it, the more the harder it blows, and none is over the room of the shader") {
    val waves = new WaterWaves
    var before = 0.0
    for (speed <- ArraySeq(0.0, 0.5, 2.0, 4.0, 8.0, 20.0)) {
      var most = 0
      for (turn <- 0 until 64) {
        val way = turn * Math.PI / 32
        waves.follow(speed * Math.cos(way), speed * Math.sin(way), longest = 45, seconds = 3, anchorX = 0, anchorZ = 0)
        most = Math.max(most, waves.count)
        for (i <- 0 until waves.count) assert(waves.floats(4 * i) * Math.cos(way) + waves.floats(4 * i + 1) * Math.sin(way) > 0)
      }
      assert(most <= WaterWaves.most && waves.slopes >= before && waves.slopes < 0.1, s"$speed m/s: $most trains, ${waves.slopes}")
      before = waves.slopes
    }
    waves.follow(20, 0, longest = 2, seconds = 3, anchorX = 0, anchorZ = 0)
    val (long, short) = (0 until waves.count).partition(i => 2 * Math.PI / Math.hypot(waves.floats(4 * i), waves.floats(4 * i + 1)) > 4)
    def slopesOf(trains: Seq[Int]): Double = trains.map(i => 0.5 * Math.pow(Math.hypot(waves.floats(4 * i), waves.floats(4 * i + 1)) * waves.floats(4 * i + 3), 2)).sum
    assert(slopesOf(long) < 0.01 * slopesOf(short), "hardly any wave is twice as long as the longest that is asked for")
  }

  test("what the shader sums of waves has the mean slope that is told, whatever the wind") {
    val random = new Random(1)
    val waves = new WaterWaves
    for (speed <- ArraySeq(1.0, 3.0, 9.0)) {
      waves.follow(speed, 0.3 * speed, longest = 45, seconds = 77, anchorX = 0, anchorZ = 0)
      val squares = ArraySeq.fill(4000)(slopeAt(waves, random.between(-500.0, 500.0), random.between(-500.0, 500.0))).map((x, z) => x * x + z * z)
      val mean = squares.sum / squares.size
      assert(Math.abs(mean / (waves.slopes - waves.ripples) - 1) < 0.1, s"$speed m/s: $mean, told ${waves.slopes - waves.ripples}")
    }
  }

  test("a wind that turns a little changes the waves a little: none leaps") {
    val waves = new WaterWaves
    def at(way: Double): (Double, Double) = {
      waves.follow(5 * Math.cos(way), 5 * Math.sin(way), longest = 45, seconds = 12, anchorX = 0, anchorZ = 0)
      slopeAt(waves, 3, 4)
    }
    for (i <- 0 until 1000) {
      val (one, other) = (at(i * 0.00628), at((i + 1) * 0.00628))
      assert(Math.hypot(one(0) - other(0), one(1) - other(1)) < 0.02)
    }
  }
}
