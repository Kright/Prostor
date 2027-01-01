package me.kright.prostor.nature

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.grass.{GrassCards, GrassMesh, GrassPresses, GrassThinning}
import me.kright.prostor.vulkan.VulkanPhysicalDevice

import scala.collection.immutable.ArraySeq

/** white grass on a black ground, in still air */
class GrassSuite extends NatureTests {
  private val white = {
    val color = LinearColor(0.8, 0.8, 0.8)
    GrassLook(green = color, dry = color, heath = color, flowers = 0)
  }
  private val level = Land((_, _) => 20, cover = (_, _) => 0)

  private def withGrass(card: VulkanPhysicalDevice, land: Land, look: GrassLook = white)(body: (ProstorApp, Ground, Grass) => Unit): Unit =
    withGround(card, land, types = Grass.types) { (app, ground) => body(app, ground, new Grass(app, ground.windows, new Wind(app, x = 0, z = 0), look)) }

  private def settle(app: ProstorApp, ground: Ground, camera: FlyingCamera, grass: Grass): Unit = {
    for (_ <- 0 until 4) turn(app, ground, camera, grass)
    assert(grass.isReady)
  }

  /** share of the picture that is grass, straight from above */
  private def grown(card: VulkanPhysicalDevice, land: Land, look: GrassLook = white, x: Double = 0): Double = {
    var share = 0.0
    withGrass(card, land, look) { (app, ground, grass) =>
      settle(app, ground, over(land, x, 0, up = 5, pitch = -0.5 * Math.PI), grass)
      share = holes(app).toDouble / (app.width * app.height)
    }
    share
  }

  cardTest("it grows on a meadow, thin under crowns, and not on a road, sand, snow or a steep slope") { card =>
    val meadow = grown(card, level)
    val underCrowns = grown(card, Land((_, _) => 20, cover = (_, _) => 1))
    info(f"$meadow%.3f of a meadow, $underCrowns%.3f under crowns, ${grown(card, level, white.copy(isCards = true))}%.3f by cards")
    assert(meadow > 0.1 && underCrowns < 0.3 * meadow)
    assert(grown(card, level.withRoads(Road.asphalt(Array(Pga3dPoint(0, 0, -100), Pga3dPoint(0, 0, 100)), width = 30, lines = false))) == 0)
    assert(grown(card, Land((_, _) => 0.2, water = 0, cover = (_, _) => 0)) == 0)
    assert(grown(card, Land((_, _) => 900, cover = (_, _) => 0)) == 0)
    val steep = Land((x, _) => 1.4 * x, cover = (_, _) => 0)
    assert(grown(card, steep, x = 100) == grown(card, steep, GrassLook.none, x = 100), "the sky is seen beside it")
  }

  cardTest("each blade stands on the drawn ground of a slope, and none is higher than the look says") { card =>
    val land = Land((x, z) => 40 + 6 * Math.sin(x / 15) + 4 * Math.cos(z / 11), cover = (_, _) => 0)
    withGrass(card, land) { (app, ground, grass) =>
      settle(app, ground, over(land, 5, 5, up = 6, pitch = -0.5 * Math.PI), grass)
      val heights = blades(app, land)
      assert(heights.size > 40 && heights.forall(up => up > -0.03 && up < white.tall + 0.03), heights.sorted)
    }
  }

  cardTest("no blade has its root in a plot, and beside it they stand") { card =>
    val land = level.withPlots(Plot.rectangle(-50, -50, 50, 0))
    withGrass(card, land) { (app, ground, grass) =>
      settle(app, ground, over(land, 0, 0, up = 5, pitch = -0.5 * Math.PI), grass)
      val places = (for (x <- ArraySeq.range(0, app.width, 16); y <- ArraySeq.range(0, app.height, 16)) yield app.pick(x, y).headOption).flatten.filter(hit => hit.pixels == 0 && hit.node.name == "grass").map(_.place.z)
      // it leans over the border
      assert(places.count(_ > 0) > 40 && places.forall(_ > -white.tall), places.sorted.take(5))
    }
  }

  /** metres over the ground where grass is seen */
  private def blades(app: ProstorApp, land: Land, half: Int = 170): ArraySeq[Double] =
    (for (x <- ArraySeq.range(-half, half, 12); y <- ArraySeq.range(-half, half, 12)) yield app.pick(app.width / 2 + x, app.height / 2 + y).headOption)
      .flatten.filter(hit => hit.pixels == 0 && hit.node.name == "grass").map(hit => hit.place.y - land.height(hit.place.x, hit.place.z))

  cardTest("it lies under a wheel, and stands again in the frame after it") { card =>
    withGrass(card, level) { (app, ground, grass) =>
      val camera = over(level, 0, 0, up = 4, pitch = -0.5 * Math.PI)
      settle(app, ground, camera, grass)
      val (before, stands) = (light(app).stored, blades(app, level, half = 100))
      grass.press(FlatArray.from(ArraySeq(Pga3dPoint(0, 20, 0))), radius = 2)
      turn(app, ground, camera, grass)
      val lies = blades(app, level, half = 100)
      info(f"from ${stands.sum / stands.size}%.3f m to ${lies.sum / lies.size}%.3f")
      assert(lies.sum / lies.size < 0.6 * stands.sum / stands.size)
      grass.press(FlatArray.from(ArraySeq(Pga3dPoint(0, 26, 0))), radius = 2)
      turn(app, ground, camera, grass)
      assert(java.util.Arrays.equals(before, light(app).stored), "what is high over it does not press it")
    }
  }

  cardTest("beyond its end the picture is to the bit that without it, and so all of it with a look of none") { card =>
    val camera = over(level, 0, 0, up = 1.5, pitch = -0.2)
    val look = white.copy(end = 20)
    val pixels = ArraySeq(look, GrassLook.none).map { look =>
      var found = Array.empty[Byte]
      withGrass(card, level, look) { (app, ground, grass) =>
        settle(app, ground, camera, grass)
        found = light(app).stored
        // rows that see the ground beyond 22 m
        assert(app.pick(app.width / 2, 40).headOption.forall(hit => (hit.place - camera.position).norm > 22))
        grass.look = GrassLook.none
        for (_ <- 0 until 2) turn(app, ground, camera, grass)
        withoutGrass(card, camera) { bare => assert(java.util.Arrays.equals(bare, light(app).stored)) }
      }
      found
    }
    val far = pixels(0).length / 360 * 40
    assert(java.util.Arrays.equals(pixels(0).take(far), pixels(1).take(far)))
    assert(!java.util.Arrays.equals(pixels(0), pixels(1)))
  }

  private def withoutGrass(card: VulkanPhysicalDevice, camera: FlyingCamera)(body: Array[Byte] => Unit): Unit =
    withGround(card, level, types = Grass.types) { (app, ground) =>
      for (_ <- 0 until 4) turn(app, ground, camera)
      body(light(app).stored)
    }

  cardTest("the picture does not depend on the way the eye has come") { card =>
    val hills = Land(Lands.hills(high = 30, seed = 3), cover = (_, _) => 0)
    val pictures = ArraySeq(0, 30).map { steps =>
      var found = Array.empty[Byte]
      withGrass(card, hills) { (app, ground, grass) =>
        for (i <- steps to 1 by -1) turn(app, ground, over(hills, 70 - 7.3 * i, -90 + 5.1 * i, up = 2), grass)
        settle(app, ground, over(hills, 70, -90, up = 2, pitch = -0.2), grass)
        found = light(app).stored
      }
      found
    }
    assert(java.util.Arrays.equals(pictures(0), pictures(1)))
  }

  cardTest("another density or cards take the place of what is shown when they are there, a colour at once") { card =>
    withGrass(card, level) { (app, ground, grass) =>
      val camera = over(level, 0, 0, up = 5, pitch = -0.5 * Math.PI)
      settle(app, ground, camera, grass)
      val dense = holes(app)
      grass.look = white.copy(density = 0.25)
      assert(!grass.isReady)
      for (_ <- 0 until 4) {
        turn(app, ground, camera, grass)
        assert(holes(app) > 0, "never without grass")
      }
      assert(grass.isReady && holes(app) < 0.5 * dense)
      grass.look = grass.look.copy(green = LinearColor.black, dry = LinearColor.black)
      turn(app, ground, camera, grass)
      assert(grass.isReady && holes(app) < 0.1 * dense)
      grass.close()
      turn(app, ground, camera)
      assert(holes(app) == 0)
    }
  }

  test("a coarser version begins where the blades that it lacks have gone") {
    for ((shares, wide) <- ArraySeq(GrassMesh.shares -> GrassThinning.wide, GrassCards.shares -> GrassCards.wide); pixel <- ArraySeq(0.0005, 0.001, 0.002); share <- shares) {
      val far = GrassThinning.distanceOf(share, wide, pixel) + GrassThinning.slope
      val stays = Math.pow(Math.max(far * GrassThinning.narrowest * pixel / wide, 1), -GrassThinning.power)
      assert(Math.abs(stays - share) < 1e-9)
    }
  }

  test("of many wheels the nearest to the eye press, whoever told them") {
    val presses = new GrassPresses
    presses.add(FlatArray.from(ArraySeq.tabulate(20)(i => Pga3dPoint(100 - i, 0, 0))), radius = 0.5)
    presses.add(FlatArray.from(ArraySeq(Pga3dPoint(1, 2, 3))), radius = 0.25)
    assert(presses.choose(Pga3dPoint(0, 0, 0)) == GrassPresses.most)
    assert(presses.floats.take(8).toSeq == Seq(1f, 2f, 3f, 0.25f, 81f, 0f, 0f, 0.5f))
    assert(ArraySeq.tabulate(GrassPresses.most - 1)(i => presses.floats(4 * i + 4)).toSet == (81 to 87).map(_.toFloat).toSet)
    presses.clear()
    assert(presses.choose(Pga3dPoint(0, 0, 0)) == 0)
  }
}
