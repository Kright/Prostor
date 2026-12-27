package me.kright.prostor.sky

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{EnvironmentAsker, SkyQuestion, TestCameras}
import me.kright.prostor.glsl.{GlslReplacement, ReplacingCompiler}
import me.kright.prostor.sky.TestSky.*
import me.kright.prostor.vulkan.VulkanGlslSuite
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What must hold between the functions of a sky, whatever its numbers are. */
class SkySuite extends VulkanGlslSuite, SkyTests {
  private val random = new Random(7)

  private def direction(): Pga3dVector = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm

  private def isGood(light: Pga3dVector): Boolean = ArraySeq(light.x, light.y, light.z).forall(c => c >= 0 && c < Double.PositiveInfinity)

  /** of the luminances, as a share of the larger */
  private def difference(a: Pga3dVector, b: Pga3dVector): Double = Math.abs(luminance(a) - luminance(b)) / Math.max(luminance(a), luminance(b))

  skyTest("the lux of the whole sky are the integral of what the eye sees, for surfaces turned anywhere") { test =>
    // rings of equal height, finer to the horizon, where the sky changes fastest
    val rows = 400
    val around = 180
    val rings = ArraySeq.tabulate(rows) { i =>
      val part = 2 * (i + 0.5) / rows - 1
      (elevation = 90 * part * Math.abs(part), width = 180 * Math.abs(part) * 2 / rows)
    }
    val samples = for (ring <- rings; i <- 0 until around) yield {
      val solid = Math.cos(Math.toRadians(ring.elevation)) * Math.toRadians(ring.width) * 2 * Math.PI / around
      (towards(360.0 * i / around, ring.elevation), solid)
    }
    val normals = ArraySeq(up, -up, towards(180, 0), towards(0, 0), towards(90, 45), towards(250, -30))
    for ((elevation, height) <- ArraySeq((50.0, 0.0), (3.0, 0.0), (-5.0, 0.0), (30.0, 10_000.0))) {
      test.sky.sun = towards(180, elevation)
      val seen = test.radiance(samples.map(_._1), height)
      val found = test.illuminance(normals, height)
      for ((normal, lux) <- normals.zip(found)) {
        val sum = samples.indices.map(i => seen(i) * (Math.max(samples(i)._1 antiDotI normal, 0) * samples(i)._2)).reduce(_ + _)
        assert(difference(sum, lux) < 0.015, s"the sun at $elevation, $height m up, a surface to $normal: $sum by hand, $lux")
      }
    }
  }

  skyTest("a rough mirror sees the mean over its lobe") { test =>
    test.sky.sun = towards(180, 30)
    val count = 4096
    for (mirror <- ArraySeq(towards(180, 45), towards(20, 3), towards(90, -20), up); roughness <- ArraySeq(0.25, 0.5, 0.75, 1.0)) {
      val side = (if (Math.abs(mirror.y) > 0.9) Pga3dVector(1, 0, 0) else Pga3dVector.crossRightHanded(mirror, up)).normalizedByNorm
      val other = Pga3dVector.crossRightHanded(mirror, side)
      val alpha = roughness * roughness
      val lobe = ArraySeq.tabulate(count) { i =>
        val share = (i + 0.5) / count
        val turn = i * 2.399963
        val cosine = Math.sqrt((1 - share) / (1 + (alpha * alpha - 1) * share))
        val sine = Math.sqrt(1 - cosine * cosine)
        val halfway = mirror * cosine + side * (sine * Math.cos(turn)) + other * (sine * Math.sin(turn))
        halfway * (2 * cosine) - mirror
      }.filter(_.antiDotI(mirror) > 0)
      val weights = lobe.map(_ antiDotI mirror)
      val expected = test.radiance(lobe.map(d => d.normalizedByNorm)).zip(weights).map(_ * _).reduce(_ + _) * (1 / weights.sum)
      val found = test.radiance(ArraySeq(mirror), roughness = roughness).head
      assert(difference(expected, found) < 0.06, s"$mirror, $roughness: $expected by hand, $found")
    }
  }

  skyTest("a reflection goes evenly from a sharp to a rough one") { test =>
    test.sky.sun = towards(180, 20)
    val directions = ArraySeq(towards(180, 26), towards(180, -3), towards(0, 1), towards(60, 40), up)
    val steps = 200
    val byRoughness = ArraySeq.tabulate(steps)(i => test.radiance(directions, roughness = (i + 1.0) / steps))
    val sharp = test.radiance(directions)
    for (i <- directions.indices) {
      assert(difference(sharp(i), byRoughness(0)(i)) < 0.01)
      for (k <- 1 until steps) assert(difference(byRoughness(k)(i), byRoughness(k - 1)(i)) < 0.06, s"${directions(i)} at ${k.toDouble / steps}")
    }
  }

  skyTest("the disc of the sun and of the moon in every phase shows the lux of its light, and only to the eye") { test =>
    def check(radius: Double, height: Double = 0): Unit = {
      test.lux(height)
      val body = test.sky.lights.head.towards
      val side = Pga3dVector.crossRightHanded(body, up).normalizedByNorm
      val other = Pga3dVector.crossRightHanded(body, side)
      val grid = 121
      val step = 2.4 * radius / grid
      val directions = for (y <- ArraySeq.range(0, grid); x <- ArraySeq.range(0, grid)) yield {
        (body + side * ((x + 0.5) * step - 1.2 * radius) + other * ((y + 0.5) * step - 1.2 * radius)).normalizedByNorm
      }
      val withDisc = test.radiance(directions, height, withDiscs = true)
      val without = test.radiance(directions, height)
      val lux = withDisc.zip(without).map(_ - _).reduce(_ + _) * (step * step)
      val light = vector(test.sky.lights.head.illuminance)
      // the lower half of a low sun is redder and darker than the middle, which is what the light has
      val most = if (body.y > 0.2) 0.02 else 0.07
      assert(difference(lux, light) < most && Math.abs(lux.x / light.x - 1) < most,
        s"$body: $lux in the disc, $light in the light")
    }

    for (elevation <- ArraySeq(90.0, 60.0, 20.0, 5.0, 1.0)) {
      test.sky.sun = towards(137, elevation)
      check(Planet.earth.sunRadius)
    }
    test.sky.sun = towards(137, 15)
    check(Planet.earth.sunRadius, height = 10_000)
    test.sky.sun = towards(260, -30)
    for (moon <- ArraySeq(towards(80, 30), towards(170, 40), towards(200, 10), towards(265, 5))) {
      test.sky.moon = moon
      check(Planet.earth.moonRadius)
    }
  }

  skyTest("a sun that stands a third of a degree under the horizon is seen over it, by a sixth flatter than wide, and air that bends nothing hides it") { test =>
    test.sky.sun = towards(180, -0.3)
    val step = 0.005
    def isOnDisc(directions: ArraySeq[Pga3dVector]): ArraySeq[Boolean] = test.radiance(directions, withDiscs = true).map(luminance(_) > 2e5)

    def upperEdge(): Double = isOnDisc(ArraySeq.tabulate(200)(i => towards(180, i * step))).lastIndexOf(true) * step

    val edge = upperEdge()
    val middle = Math.toDegrees(Math.asin(test.sky.lights.head.towards.y))
    val across = isOnDisc(ArraySeq.tabulate(200)(i => towards(180 + (i - 100) * step, middle))).count(identity) * step
    assert(middle > 0.1 && middle < 0.35 && Math.abs(across - 2 * Math.toDegrees(Planet.earth.sunRadius)) < 0.02, s"$middle, $across")
    val flatness = (edge - middle) / Math.toDegrees(Planet.earth.sunRadius)
    info(f"at $middle%.2f degrees, $across%.3f wide, its upper half $flatness%.2f of a round one")
    assert(flatness > 0.8 && flatness < 0.9)
    assert(test.lux().direct > 0)

    test.sky.planet = TestSky.straight
    assert(upperEdge() < 0 && test.lux().direct < 1e-3)
  }

  skyTest("the middle of the sun is of 1.6e9 cd/m2 at noon and its edge is darker") { test =>
    test.sky.sun = towards(180, 60)
    val Seq(middle, edge, outside) = test.radiance(ArraySeq(towards(180, 60), towards(180, 60 + 0.24), towards(180, 60 + 0.3)), withDiscs = true): @unchecked
    assert(luminance(middle) > 1.5e9 && luminance(middle) < 2.1e9, s"$middle")
    assert(luminance(edge) > 0.5 * luminance(middle) && luminance(edge) < 0.8 * luminance(middle), s"$edge")
    assert(luminance(outside) < 1e6)
  }

  skyTest("the sun goes under the horizon without a step of its light, of the sky and of what the air adds") { test =>
    val step = 0.02
    val watched = ArraySeq(up, towards(180, 0.5), towards(180, 10), towards(0, 3), towards(90, -5))
    var before: ArraySeq[Double] | Null = null
    var changeBefore: ArraySeq[Double] | Null = null
    for (i <- 0 to 1100) {
      test.sky.sun = towards(180, 2 - i * step)
      val seen = test.radiance(watched) ++ test.illuminance(ArraySeq(up)) ++ test.air(ArraySeq((towards(180, 0), 5000.0)))
      val direct = luminance(vector(test.sky.lights.head.illuminance))
      val now = seen.map(luminance) :+ (direct + luminance(test.illuminance(ArraySeq(up)).head))
      val last = before
      if (last != null) {
        val change = now.zip(last).map(_ / _)
        val lastChange = changeBefore
        for (k <- now.indices) {
          assert(Math.abs(change(k) - 1) < 0.09, s"number $k at ${2 - i * step} degrees: ${last(k)}, then ${now(k)}")
          if (lastChange != null) assert(Math.abs(change(k) - lastChange(k)) < 0.035, s"number $k at ${2 - i * step} degrees: ${lastChange(k)}, then ${change(k)} times")
        }
        changeBefore = change
      }
      before = now
    }
  }

  deviceTest("by day and at dusk the sky is that of a march of a thousand steps, and noon has no more of them than it needs") {
    withScope { scope =>
      val many = SkyGlsl.seen.text.replace("ray.end, 16, push.steps", "ray.end, 128, 1000").nn
      val sky = scope(new TestSky(glsl))
      val exact = scope(new TestSky(new ReplacingCompiler(glsl, ArraySeq(new GlslReplacement("seen.comp", many)))))
      val directions = for (aside <- ArraySeq(0.0, 15, 40, 90, 180); height <- ArraySeq(0.3, 1.0, 2.5, 5, 9, 15, 25, 45, 90)) yield towards(180 + aside, height)
      for (elevation <- ArraySeq(60.0, 10, 2, 0, -2, -4, -6, -8, -10, -12, -14)) {
        val heavens = Heavens(towards(180, elevation))
        sky.sky.heavens = heavens
        exact.sky.heavens = heavens
        val errors = sky.radiance(directions).zip(exact.radiance(directions)).map((a, b) => ArraySeq(a.x / b.x, a.y / b.y, a.z / b.z).map(ratio => Math.abs(ratio - 1)).max)
        info(f"$elevation%.0f degrees: ${EyeTables.stepsFor(Math.sin(Math.toRadians(elevation)))} steps, ${100 * errors.sum / errors.size}%.1f %% off, ${100 * errors.max}%.1f at most")
        assert(errors.max < 0.04 && errors.sum / errors.size < 0.01, s"$elevation")
      }
      assert(EyeTables.stepsFor(sunRise = 0.01) == 28)
    }
  }

  skyTest("a climb from the ground to 20 km has no jumps") { test =>
    test.sky.sun = towards(180, 15)
    val watched = ArraySeq(up, towards(180, 5), towards(0, 2), towards(90, -20), -up)
    def at(height: Double): ArraySeq[Double] = {
      (test.radiance(watched, height) ++ test.illuminance(ArraySeq(up, -up), height) ++
        test.air(ArraySeq((towards(90, 1), 10_000.0), (towards(0, -30), 1000.0)), height)).map(luminance)
    }

    for (height <- ArraySeq(0, 1, 2, 5, 10, 30, 100, 300, 1000, 1200, 3000, 5000, 9999, 12_000, 15_000, 19_999)) {
      for ((a, b) <- at(height).zip(at(height + 1))) assert(Math.abs(a / b - 1) < 0.004, s"from $height m a metre up: $a, then $b")
    }
    val climb = ArraySeq.tabulate(101)(i => at(i * 200.0))
    for (i <- 1 to 100; k <- climb(i).indices) assert(Math.abs(climb(i)(k) / climb(i - 1)(k) - 1) < 0.35, s"number $k, to ${i * 200} m")
  }

  skyTest("numbers are there and are not negative straight up, down, along the horizon, with the sun and the moon anywhere") { test =>
    val special = ArraySeq(up, -up, Pga3dVector(1, 0, 0), Pga3dVector(-1, 0, 0), Pga3dVector(0, 0, 1), Pga3dVector(0, 0, -1),
      Pga3dVector(0, -0.0, -1), Pga3dVector(-0.0, 1, -0.0))
    for ((sun, i) <- (special ++ ArraySeq.fill(6)(direction())).zipWithIndex; height <- ArraySeq(-500.0, 0.0, 1.0, 9000.0, 99_999.5, 1e6)) {
      test.sky.sun = sun
      test.sky.moon = if (i % 3 == 0) null else if (i % 3 == 1) sun else -sun
      val dip = Math.toDegrees(Math.atan(Math.sqrt(2 * Math.max(height, 0.5) / Planet.earth.radius)))
      val directions = special ++ ArraySeq(sun, -sun, towards(10, -dip), towards(10, -dip + 1e-5), towards(10, -dip - 1e-5)) ++ ArraySeq.fill(50)(direction())
      for (roughness <- ArraySeq(0.0, 0.1, 0.25, 0.6, 1.0)) {
        assert(test.radiance(directions, height, roughness, withDiscs = true).forall(isGood), s"$sun, $height")
      }
      assert(test.illuminance(directions, height).forall(isGood), s"$sun, $height")
      for (metres <- ArraySeq(0.0, 1e-3, 1.0, 1e4, 1e6, 1e9)) {
        val ways = directions.map((_, metres))
        assert(test.air(ways, height).forall(isGood), s"$sun, $height, $metres")
        assert(test.left(ways, height).forall(left => isGood(left) && left.x <= 1.001 && left.y <= 1.001 && left.z <= 1.001), s"$sun, $height, $metres")
      }
      assert(test.sky.lights.forall(light => isGood(vector(light.illuminance))))
    }
  }

  skyTest("two skies are equal bit for bit, and so is one that has shown another hour in between") { test =>
    val directions = ArraySeq.fill(200)(direction())
    def all(of: TestSky): ArraySeq[Pga3dVector] = {
      of.radiance(directions) ++ of.radiance(directions, roughness = 0.6) ++ of.illuminance(directions) ++ of.air(directions.map((_, 3000.0)))
    }

    test.sky.sun = towards(100, 12)
    test.sky.moon = towards(200, 50)
    val first = all(test)
    test.sky.sun = towards(100, 13)
    test.sky.planet = Planet.earth.hazy(5000)
    assert(all(test) != first)
    test.sky.sun = towards(100, 12)
    test.sky.planet = Planet.earth
    assert(all(test) == first)
    withScope { scope =>
      val other = scope(new TestSky(glsl))
      other.sky.sun = towards(100, 12)
      other.sky.moon = towards(200, 50)
      assert(all(other) == first)
    }
  }

  skyTest("in real time the disc and the light follow the sun every frame, and the tables are computed once in many") { test =>
    test.sky.planet = TestSky.straight
    val watched = ArraySeq(towards(180, 5.265), towards(180, 5.4))
    var tables = 0
    var before = Double.PositiveInfinity
    for (i <- 0 until 60) {
      test.sky.sun = towards(180, 5 - i * 0.0001)
      val list = device.queue.record("frame")(test.sky.write(_, TestCameras.at(Pga3dPoint(0, 0, 0))))
      device.queue.submit(list).await()
      if (list.record.rowCount > 0) tables += 1
      val light = test.sky.lights.head
      assert(light.towards == test.sky.sun && light.illuminance.g < before)
      before = light.illuminance.g
    }
    assert(tables > 0 && tables <= 10, s"$tables")
    val Seq(insideDisc, beside) = test.radiance(watched, withDiscs = true): @unchecked
    test.sky.sun = towards(180, 5.0)
    val Seq(stillInside, _) = test.radiance(ArraySeq(towards(180, 5.265), towards(180, 5.4)), withDiscs = true): @unchecked
    assert(luminance(insideDisc) < 1e6 && luminance(beside) < 1e6 && luminance(stillInside) > 1e7, s"$insideDisc, $beside, $stillInside")
  }

  skyTest("two viewpoints at two heights in one list see each their own sky") { test =>
    withScope { scope =>
      val asker = scope(new EnvironmentAsker(glsl, test.sky, EnvironmentAsker.radiance))
      val questions = ArraySeq.fill(50)(SkyQuestion(direction(), roughness = 0.5f))
      val origins = ArraySeq(Pga3dPoint(0, 0, 0), Pga3dPoint(5, 8000, 5))
      for (elevation <- ArraySeq(40, 41)) {
        test.sky.sun = towards(180, elevation)
        val together = asker.askFrom(origins.map(TestCameras.at), questions)
        assert(together == origins.map(asker.ask(questions, _)))
        assert(together(0) != together(1))
      }
    }
  }

  skyTest("a list that is given up leaves no tables behind that were never computed") { test =>
    test.sky.sun = towards(180, 40)
    val directions = ArraySeq.fill(50)(direction())
    val expected = test.radiance(directions)
    withScope { scope =>
      val other = scope(new TestSky(glsl))
      other.sky.sun = towards(180, 40)
      intercept[ArithmeticException](device.queue.run("broken") { list =>
        other.sky.write(list, TestCameras.at(Pga3dPoint(0, 0, 0)))
        throw new ArithmeticException
      })
      assert(other.radiance(directions) == expected)
    }
  }

  skyTest("lists that share a sky go to the device in the order they came to it, others are refused") { test =>
    val first = device.queue.record("first")(test.sky.write(_, TestCameras.at(Pga3dPoint(0, 0, 0))))
    val second = device.queue.record("second")(test.sky.write(_, TestCameras.at(Pga3dPoint(0, 0, 0))))
    assert(intercept[IllegalStateException](device.queue.submit(second)).getMessage.nn.contains("counts on the list \"first\""))
    device.queue.submit(first, second).await()
  }

  skyTest("a direction that is not a unit vector is refused") { test =>
    test.sky.sun = Pga3dVector(0, 2, 0)
    assert(intercept[IllegalArgumentException](test.lux()).getMessage.nn.contains("is a unit vector"))
    test.sky.sun = up
    test.sky.moon = Pga3dVector(Double.NaN, 0, 0)
    assert(intercept[IllegalArgumentException](test.lux()).getMessage.nn.contains("is a unit vector"))
  }

  skyTest("the lights before the first write are those of a write at the height 0") { test =>
    test.sky.sun = towards(180, 30)
    test.sky.moon = towards(0, 40)
    val before = test.sky.lights
    test.lux()
    assert(before == test.sky.lights && before.head.illuminance.g > 1e4)
  }

  skyTest("the brighter light comes first, one of two is left out while it is nothing beside the other") { test =>
    test.sky.moon = towards(0, 40)
    def lightsAt(elevation: Double): ArraySeq[Double] = {
      test.sky.sun = towards(180, elevation)
      test.lux()
      test.sky.lights.map(_.towards.z)
    }

    assert(lightsAt(30).map(Math.signum) == ArraySeq(1.0))
    assert(lightsAt(-10).map(Math.signum) == ArraySeq(-1.0))
    test.sky.moon = null
    lightsAt(-10)
    assert(test.sky.lights.map(_.illuminance.g) == ArraySeq(0.0))
  }
}
