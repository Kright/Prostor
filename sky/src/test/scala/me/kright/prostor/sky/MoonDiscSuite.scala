package me.kright.prostor.sky

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}
import me.kright.prostor.view.{Camera, ViewGroup, Viewpoint}
import me.kright.prostor.sky.TestSky.{towards, up}
import me.kright.prostor.vulkan.VulkanGlslSuite
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class MoonDiscSuite extends VulkanGlslSuite, SkyTests {
  private val radius = Planet.earth.moonRadius
  private val moon = towards(265, 12)

  /** degrees straight under it */
  private def sunUnder(angle: Double): Pga3dVector = towards(265, 12 - angle)

  /** on its disc, in radii from the middle to the right and up */
  private def onDisc(x: Double, y: Double): Pga3dVector = {
    val right = Pga3dVector.crossRightHanded(moon, up).normalizedByNorm
    (moon + (right * x + Pga3dVector.crossRightHanded(right, moon) * y) * radius).normalizedByNorm
  }

  /** a place of the moon that is seen there, in the world */
  private def placeOf(direction: Pga3dVector): Pga3dVector = {
    val aside = (direction * (1 / (direction antiDotI moon)) - moon) * (1 / Math.sin(radius))
    aside - moon * Math.sqrt(1 - aside.normSquare)
  }

  skyTest("a map lies on the moon as the moon is turned: each place has the brightness that the map has for it") { test =>
    test.sky.planet = TestSky.straight
    val random = new Random(2)
    val side = 256
    val brightness = ArrayView2dFlat[Float](side, side)
    for (row <- 0 until side; column <- 0 until side) brightness(row, column) = (1 + 0.5 * Math.sin(row * 0.05) * Math.cos(column * 0.07) + 0.001 * column).toFloat
    val map = new MoonMap(brightness)
    val directions = ArraySeq.fill(200)(onDisc(random.between(-0.65, 0.65), random.between(-0.65, 0.65)))
    for (_ <- 0 until 4) {
      val north = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian())
      val sway = Pga3dRotor.rotation(moon, (moon + Pga3dVector(random.between(-0.1, 0.1), 0, 0.1)).normalizedByNorm)
      val facing = Moon.facing(moon, north)
      val turned = Moon(moon, sway.geometric(facing.turn))
      test.sky.heavens = Heavens(sun = -moon, moon = turned)
      test.sky.moonMap = MoonMap.even
      val even = test.radiance(directions, withDiscs = true).map(_.y)
      test.sky.moonMap = map
      for (((seen, before), direction) <- test.radiance(directions, withDiscs = true).map(_.y).zip(even).zip(directions)) {
        val expected = map.at(turned.turn.reverse.sandwich(placeOf(direction)))
        assert(Math.abs(seen / before / expected - 1) < 0.01, s"$direction: ${seen / before}, on the map $expected")
      }
    }
  }

  deviceTest("the map of a moon that has become larger is read finer, though it stands as it stood") {
    val heavens = Heavens(sun = -moon, moon = Moon.facing(moon, up))
    val map = new MoonMap(ArrayView2dFlat[Float](256, 256))
    withScope { scope =>
      def mip(faces: MoonFaces, radius: Double): Float =
        faces.of(heavens, map, StarPoints.none, Planet.earth.copy(moonRadius = radius), pixelAngle = 1e-3, hasDiscs = true).mip

      val faces = scope(new MoonFaces)
      val coarse = mip(faces, radius)
      assert(mip(faces, 4 * radius) == mip(scope(new MoonFaces), 4 * radius) && mip(faces, 4 * radius) < coarse)
    }
  }

  skyTest("a view from afar has neither the sun nor the moon in its background, and the sky is as it was") { test =>
    val sun = towards(180, 40)
    test.sky.heavens = Heavens(sun = sun, moon = Moon.facing(moon, up))
    val near = Viewpoint(Pga3dPoint(0, 1, 0), ArraySeq(ViewGroup(Camera(Pga3dPoint(0, 1, 0), sun, up, Pga3dViewWindow.symmetric(0.5, 1)), x = 0, y = 0, width = 64, height = 64)))
    val beside = towards(180, 41)
    val Seq(ofNear, ofAfar) = test.behind(ArraySeq(near, near.fromAfar(10)), ArraySeq(sun, moon, beside)).map(_.map(_.y)): @unchecked
    assert(ofNear(0) > 1e4 * ofAfar(0) && ofNear(1) > ofAfar(1) && ofNear(2) == ofAfar(2))
    assert(Math.abs(ofAfar(0) / ofAfar(2) - 1) < 0.2)
  }

  skyTest("the Earth lights the dark side of a young moon, the less, the older it is") { test =>
    def upperHalf(degreesFromSun: Double): Double = {
      test.sky.heavens = Heavens(sunUnder(degreesFromSun), moon = Moon.facing(moon, up))
      val Seq(ofMoon, beside) = test.radiance(ArraySeq(onDisc(0, 0.5), onDisc(0, 1.5)), withDiscs = true): @unchecked
      ofMoon.y - beside.y
    }

    val left = new AirColumn(Planet.earth, height = 0, rise = moon.y).transmittance.g
    val byAngle = ArraySeq(30.0, 60.0, 90.0).map(upperHalf(_) / left)
    info(s"cd/m2 at 30, 60 and 90 degrees from the sun: $byAngle")
    assert(byAngle(0) > 0.3 && byAngle(0) < 0.8)
    assert(byAngle(1) < 0.9 * byAngle(0) && byAngle(2) < 0.6 * byAngle(0) && byAngle(2) > 0.05)
  }

  skyTest("an eye used to the moon sees a full one a little darker than white and the dark side of a young one, and the light on the ground stays") { test =>
    def seen(sun: Pga3dVector, direction: Pga3dVector, white: Double, adaptation: Double): Double = {
      test.sky.heavens = Heavens(sun, moon = Moon.facing(moon, up))
      test.sky.expose(white)
      test.sky.moonAdaptation = adaptation
      test.radiance(ArraySeq(direction), withDiscs = true).head.y
    }

    val byNumbers = seen(-moon, moon, white = 1, adaptation = 0)
    val onGround = test.lux()
    assert(byNumbers > 1000 && Math.abs(seen(-moon, moon, white = 1, adaptation = 1) - 0.9) < 0.2)
    assert(test.lux().direct == onGround.direct && test.lux().sky == onGround.sky)
    val between = seen(-moon, moon, white = 1, adaptation = 0.8)
    assert(between > 2 && between < 0.01 * byNumbers)
    assert(seen(-moon, moon, white = 1e5, adaptation = 1) == byNumbers)

    val dark = seen(sunUnder(30), onDisc(0, 0.5), white = 0.01, adaptation = 1)
    assert(dark > 0.002 && dark < 0.006, dark)
  }
}
