package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.sky.TestSky.*
import me.kright.prostor.vulkan.VulkanGlslSuite

import scala.collection.immutable.ArraySeq

/** The air between two places. */
class AirSuite extends VulkanGlslSuite, SkyTests {
  private val eye = 0.5

  skyTest("the visibility is where 2 % of contrast is left, in haze and in fog") { test =>
    for ((planet, metres) <- ArraySeq((Planet.earth.hazy(30_000), 30_000.0), (Planet.earth.hazy(3000), 3000.0), (Planet.earth.foggy(200, 100), 200.0))) {
      test.sky.planet = planet
      val left = test.left(ArraySeq((towards(90, 0), metres))).head
      assert(Math.abs(left.y - 0.02) < 0.002, s"$metres: $left")
    }
  }

  skyTest("so near that the air takes less than is seen there is none, it begins without a step, and in a fog it begins at once") { test =>
    val directions = ArraySeq(up, -up, towards(0, 1), towards(90, 0), towards(180, -20))
    for ((planet, visibility) <- ArraySeq((Planet.earth, 60_000.0), (Planet.earth.hazy(2000), 2000.0), (Planet.earth.foggy(50, 20), 50.0))) {
      test.sky.planet = planet
      val within = SkyEye.clearWithin(planet)
      for (left <- test.left(directions.map((_, 0.98 * within)))) assert(left == Pga3dVector(1, 1, 1))
      for (left <- test.left(directions.map((_, 1.02 * within)))) assert(Seq(left.x, left.y, left.z).forall(share => share < 1 && share > 1 - 1.1 / 2000), s"$left")
      val further = test.left(ArraySeq((towards(90, 0), visibility / 50))).head.y
      assert(Math.abs(further - Math.pow(0.02, 1.0 / 50)) < 0.002, s"$visibility: $further")
    }
  }

  skyTest("a fog lies on the ground: from above it one sees far, and down into it one does not") { test =>
    test.sky.planet = Planet.earth.foggy(visibility = 100, scaleHeight = 20)
    assert(test.left(ArraySeq((towards(90, 0), 500.0)), height = 0).head.y < 1e-6)
    assert(test.left(ArraySeq((towards(90, 0), 500.0)), height = 200).head.y > 0.95)
    val down = test.left(ArraySeq((-up, 200 + eye)), height = 200).head.y
    // the whole column of an exponential is its scale height
    assert(Math.abs(Math.log(down) / (Math.log(0.02) * 20 / 100) - 1) < 0.05, s"$down")
  }

  skyTest("a fog takes no light: more than half of what comes to the top of it comes to the ground, from all sides") { test =>
    test.sky.sun = towards(180, 50)
    val clear = test.lux()
    test.sky.planet = Planet.earth.foggy(visibility = 100, scaleHeight = 50)
    val inFog = test.lux()
    val share = (inFog.direct + inFog.sky) / (clear.direct + clear.sky)
    assert(share > 0.5 && share < 1 && inFog.sky > 3 * inFog.direct, s"$clear, in the fog $inFog")
  }

  skyTest("what the air takes of a thing is what it takes of the sun: straight up and down through 10 km, and aside to 100 km") { test =>
    val height = 10_000.0
    for (rise <- ArraySeq(1.0, 0.5, 0.1)) {
      val direction = Pga3dVector(Math.sqrt(1 - rise * rise), rise, 0)
      val metres = Math.min((height - eye) / rise, 100_000)
      val radius = Planet.earth.radius + eye
      val over = Math.sqrt(radius * radius + metres * metres + 2 * radius * metres * rise)
      val whole = new AirColumn(Planet.earth, eye, rise).transmittance
      val rest = new AirColumn(Planet.earth, over - Planet.earth.radius, (radius * rise + metres) / over).transmittance
      val found = test.left(ArraySeq((direction, metres))).head
      for ((ofAir, expected) <- ArraySeq((found.x, whole.r / rest.r), (found.y, whole.g / rest.g), (found.z, whole.b / rest.b))) {
        assert(Math.abs(Math.log(ofAir) / Math.log(expected) - 1) < 0.015, s"$rise: $found")
      }
    }
    val down = test.left(ArraySeq((-up, height)), height - eye).head
    val above = test.left(ArraySeq((up, height - eye))).head
    assert((down - above).norm < 1e-3)
  }

  skyTest("a black thing far away goes into the sky behind it, at the horizon and over it, at every hour") { test =>
    for (elevation <- ArraySeq(50.0, 8.0, 0.5, -4.0); planet <- ArraySeq(Planet.earth, Planet.earth.hazy(20_000)); height <- ArraySeq(0.0, 3000.0)) {
      test.sky.planet = planet
      test.sky.sun = towards(180, elevation)
      for (azimuth <- ArraySeq(0, 90, 170, 180); over <- ArraySeq(0.0, 0.1, 0.5, 3.0, 40.0)) {
        val dip = Math.toDegrees(Math.atan(Math.sqrt(2 * (height + eye) / planet.radius)))
        val direction = towards(azimuth, over - dip + 1e-3)
        val air = test.air(ArraySeq((direction, 2e6)), height).head
        val sky = test.radiance(ArraySeq(direction), height).head
        assert((air - sky).norm < 0.02 * sky.norm, s"$elevation, $azimuth, $over over the horizon, $height m up: $air, the sky is $sky")
      }
      // in a haze of 20 km what stands 80 km away is not to be told from the sky
      if (planet != Planet.earth && height == 0) {
        val ways = ArraySeq(0, 90, 180).map(azimuth => (towards(azimuth, 0.05), 80_000.0))
        for ((air, sky) <- test.air(ways).zip(test.radiance(ways.map(_._1)))) assert(Math.abs(luminance(air) / luminance(sky) - 1) < 0.05, s"$elevation: $air, $sky")
      }
    }
  }

  skyTest("the ground of the planet is seen through the same air: what the air adds and what is left of the ground are what the eye sees") { test =>
    test.sky.sun = towards(180, 35)
    val onGround = test.lux()
    val ground = (onGround.direct + onGround.sky) * 0.3 / Math.PI
    for (height <- ArraySeq(100.0, 2000.0, 10_000.0); direction <- ArraySeq(-up, towards(0, -45), towards(90, -20), towards(180, -8))) {
      val metres = {
        val along = -(Planet.earth.radius + height + eye) * direction.y
        along - Math.sqrt(along * along - (height + eye) * (2 * Planet.earth.radius + height + eye))
      }
      val way = ArraySeq((direction, metres))
      val expected = luminance(test.air(way, height).head) + luminance(test.left(way, height).head) * ground
      val seen = luminance(test.radiance(ArraySeq(direction), height).head)
      assert(Math.abs(expected / seen - 1) < 0.03, s"$height m up, $direction: $expected, $seen")
    }
  }

  skyTest("air adds light evenly with distance, across the horizon too, and goes on under the ground of the planet") { test =>
    test.sky.sun = towards(180, 20)
    for (elevation <- ArraySeq(30.0, 1.0, 0.0, -0.01, -0.03, -0.1, -1.0, -20.0); height <- ArraySeq(0.0, 50.0)) {
      val ways = ArraySeq.tabulate(101)(i => (towards(140, elevation), Math.pow(10, 1 + i / 25.0)))
      val found = test.air(ways, height).map(luminance)
      for (i <- 1 until ways.size) assert(found(i) > found(i - 1) * 0.999 && found(i) < found(i - 1) * 1.35, s"$elevation, ${ways(i)._2} m: ${found(i - 1)}, ${found(i)}")
    }
    for (metres <- ArraySeq(300.0, 2000.0, 9000.0)) {
      val across = ArraySeq.tabulate(200)(i => (towards(140, 1 - i * 0.01), metres))
      val found = test.air(across).map(luminance)
      for (i <- 1 until across.size) assert(Math.abs(found(i) / found(i - 1) - 1) < 0.02, s"$metres m, ${across(i)._1}: ${found(i - 1)}, ${found(i)}")
    }
  }

  skyTest("light scattered once in thin air is that of a sum by hand in small steps") { test =>
    val thin = ReferenceSky.thin(Planet.earth, share = 0.01)
    test.sky.planet = thin
    for (elevation <- ArraySeq(50.0, 5.0, -3.0); height <- ArraySeq(0.0, 10_000.0)) {
      test.sky.sun = towards(180, elevation)
      val most = if (elevation > 0) 0.015 else 0.05
      val reference = new ReferenceSky(thin, height + eye, test.sky.sun)
      val directions = ArraySeq(up, towards(180, 20), towards(0, 30), towards(90, 5), towards(180, 1), towards(0, -10), -up)
        .filter(d => height > 0 || d.y > 0)
      for ((direction, seen) <- directions.zip(test.radiance(directions, height))) {
        val expected = reference.radiance(direction)
        assert((seen - expected).norm < most * expected.norm, s"$elevation, $height, $direction: $seen, by hand $expected")
      }
    }
  }

  skyTest("another planet is other numbers: under red dust the sky is red, and the sun is weaker") { test =>
    val dust = AirLayer(scattering = PerChannel(3.0, 2.4, 1.5) * 1e-5, absorption = PerChannel(0.1, 0.3, 0.8) * 1e-5, scaleHeight = 11_000, forward = 0.7)
    test.sky.sun = towards(180, 40)
    val onEarth = test.lux()
    test.sky.planet = Planet.earth.copy(radius = 3_390_000, haze = dust, molecules = AirLayer(PerChannel(0.1, 0.2, 0.5) * 1e-6, PerChannel.zero, 11_000, 0),
      sunlight = me.kright.prostor.view.Illuminance(62_000, 56_000, 55_000), sunRadius = 0.0031)
    val zenith = test.radiance(ArraySeq(up)).head
    assert(zenith.x > 1.3 * zenith.z, s"$zenith")
    val lux = test.lux()
    assert(lux.direct < 0.5 * onEarth.direct && lux.sky > 3000, s"$lux")
  }
}
