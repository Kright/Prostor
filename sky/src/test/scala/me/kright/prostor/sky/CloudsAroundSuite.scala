package me.kright.prostor.sky

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.TestCameras
import me.kright.prostor.sky.TestSky.{luminance, towards, up}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** clouds for an eye that is near them, among them and over them */
class CloudsAroundSuite extends VulkanGlslSuite, SkyTests {
  /** of the usual clouds, m */
  private val (base, top) = (1300.0, 2200.0)
  private val around = for (elevation <- ArraySeq(-70, -40, -20, -8, -2, 2, 8, 20, 40, 70); azimuth <- 7 until 360 by 15) yield towards(azimuth, elevation)
  private val places = ArraySeq.tabulate(1024)(i => Pga3dPoint((i % 32) * 750.0, 0, (i / 32) * 750.0))

  private def cloudyTest(name: String, cover: Double = 0.6, detail: CloudsDetail = TestSky.detail)(body: VulkanDevice ?=> TestSky => Unit): Unit = deviceTest(name) {
    withScope { scope =>
      val cloudy = scope(new TestSky(glsl, Clouds(cover, high = HighClouds(cover = 0)), detail))
      cloudy.sky.sun = towards(180, 40)
      body(cloudy)
    }
  }

  /** a place at a height where no light comes through 200 m to any side */
  private def inside(cloudy: TestSky, height: Double): Pga3dPoint = {
    Iterator.tabulate(400)(i => Pga3dPoint(i % 20 * 300.0, height, i / 20 * 300.0)).find(isDense(cloudy, _)).getOrElse(fail(s"no cloud around any place at $height m"))
  }

  private def isDense(cloudy: TestSky, place: Pga3dPoint): Boolean = {
    // each place is a viewpoint of its own: all of their pictures are computed anew
    cloudy.leftFrom(place, for (azimuth <- ArraySeq(0, 90, 180, 270); elevation <- ArraySeq(-30, 30)) yield (towards(azimuth, elevation), 200.0)).forall(_ < 0.01)
  }

  cloudyTest("in a cloud by a low sun it is lighter and warmer towards the sun than away from it, lighter above than below, and about as bright as a cloud in the sun is from outside", cover = 0.4) { cloudy =>
    val ways = ArraySeq(towards(180, 0), towards(0, 0), towards(90, 60), towards(90, -60))
    cloudy.sky.sun = towards(180, 11)
    val places = Iterator.tabulate(400)(i => Pga3dPoint(i % 20 * 300.0, 1450, i / 20 * 300.0)).filter(isDense(cloudy, _)).take(6).to(ArraySeq)
    val seen = places.map(cloudy.behind(_, ways))
    def mean(way: Int): Pga3dVector = seen.map(_(way)).reduce(_ + _) / places.size
    val Seq(toSun, away, up, down) = ways.indices.map(mean): @unchecked
    val outside = cloudy.behind(Pga3dPoint(0, 300, 0), for (elevation <- ArraySeq(5, 10, 15, 20, 25, 30, 35); azimuth <- -60 to 60 by 10) yield towards(azimuth, elevation)).map(luminance).max
    info(f"${luminance(toSun)}%.0f cd/m2 towards the sun, ${luminance(away)}%.0f away, ${luminance(up)}%.0f up, ${luminance(down)}%.0f down, a cloud in the sun $outside%.0f")
    assert(luminance(toSun) > 1.15 * luminance(away) && luminance(toSun) < 3 * luminance(away))
    assert(toSun.x / toSun.z > 1.02 * away.x / away.z)
    assert(luminance(up) > 1.05 * luminance(down))
    assert(luminance(away) > 0.35 * outside && luminance(toSun) < 2 * outside)
  }

  cloudyTest("in a cloud there are thinner and thicker places: of what is 15 m away more is left in some") { cloudy =>
    val places = Iterator.tabulate(400)(i => Pga3dPoint(i % 20 * 300.0, 1450, i / 20 * 300.0)).filter(isDense(cloudy, _)).take(12).to(ArraySeq)
    val left = places.map(place => cloudy.leftFrom(place, ArraySeq((towards(0, 0), 15.0))).head).sorted
    info(left.map(share => f"$share%.2f").mkString(" "))
    assert(left.last > left.head + 0.15)
  }

  /** how much all of it changes to the next one, in the mean of logarithms */
  private def stepsOf(seen: ArraySeq[(Double, ArraySeq[Double])]): ArraySeq[(Double, Double)] = seen.zip(seen.tail).map { case ((at, before), (_, now)) =>
    (at, before.zip(now).map((a, b) => Math.abs(Math.log(b / a))).sum / before.size)
  }

  cloudyTest("nothing jumps while the eye rises through the clouds and out of them: the largest changes in 5 m are the sum of small ones") { cloudy =>
    assume(!device.physical.driver.startsWith("llvmpipe"), "it draws clouds for minutes")
    def seenAt(height: Double): ArraySeq[Double] = {
      cloudy.cloudy.forgetViews()
      cloudy.behind(Pga3dPoint(0, height, 0), around).map(luminance) :+ luminance(cloudy.illuminance(ArraySeq(up), height).head)
    }
    val rise = stepsOf(ArraySeq.range(400, 2900, 5).map(_.toDouble).map(height => (height, seenAt(height))))
    info(f"a mean step of ${100 * rise.map(_._2).sum / rise.size}%.2f %%, ${100 * rise.map(_._2).max}%.2f %% at most")
    for ((height, step) <- rise.sortBy(-_._2).take(12)) {
      val parts = stepsOf(ArraySeq.tabulate(11)(i => height + 0.5 * i).map(at => (at, seenAt(at)))).map(_._2)
      assert(parts.max < 0.4 * step, s"$height m: $step of $parts")
    }
  }

  cloudyTest("nothing jumps at 100 m/s through clouds, a list for each 120th of a second, while far pictures are drawn anew", detail = CloudsDetail(side = 1024, seconds = 0.25)) { cloudy =>
    assume(!device.physical.driver.startsWith("llvmpipe"), "it draws clouds for minutes")
    val frames = for (i <- ArraySeq.range(0, 240)) yield {
      cloudy.cloudy.advance(1.0 / 120)
      (i.toDouble, cloudy.behind(Pga3dPoint(100.0 * i / 120, 1700, 0), around).map(luminance))
    }
    val steps = stepsOf(frames).map(_._2)
    val jumps = for (i <- 2 until steps.size - 2) yield steps(i) - Math.max(steps(i - 2), steps(i + 2))
    info(f"a mean step of ${100 * steps.sum / steps.size}%.2f %%, ${100 * steps.max}%.2f %% at most, ${100 * jumps.max}%.2f %% over those around it")
    assert(steps.max < 0.05 && jumps.max < 0.01)
  }

  deviceTest("a leap of the eye by 180 m in one frame shows each cloud once in all that follow: no picture is drawn for an eye that would go on so") {
    assume(!device.physical.driver.startsWith("llvmpipe"), "it draws clouds for minutes")
    withScope { scope =>
      val clouds = Clouds(cover = 0.3, wind = Pga3dVector.zero, high = HighClouds(cover = 0))
      val cloudy = scope(new TestSky(glsl, clouds, CloudsDetail(side = 1024)))
      cloudy.sky.sun = towards(180, 40)
      val ahead = for (elevation <- ArraySeq.range(4, 40); azimuth <- ArraySeq.range(0, 60, 2)) yield towards(azimuth, elevation)
      def seenAt(height: Double): ArraySeq[Double] = {
        cloudy.cloudy.advance(1.0 / 60)
        cloudy.behind(Pga3dPoint(0, height, 0), ahead).map(luminance)
      }
      for (_ <- 0 until 50) seenAt(200)
      val after = ArraySeq.fill(150)(seenAt(380))
      cloudy.cloudy.forgetViews()
      val right = seenAt(380)
      val off = after.map(seen => stepsOf(ArraySeq((0.0, right), (1.0, seen))).head(1))
      info(f"off by ${100 * off.head}%.1f %% at once, ${100 * off.max}%.1f %% at most, in frame ${off.indexOf(off.max)}, ${100 * off.last}%.1f %% at last")
      assert(off.max < 1.1 * off.head + 0.002 && off.last < 0.002)
    }
  }

  cloudyTest("a smooth surface over clouds and among them mirrors them as they are seen, under the horizon too, with no line at it", detail = CloudsDetail(side = 1024)) { cloudy =>
    assume(!device.physical.driver.startsWith("llvmpipe"), "it draws clouds for minutes")
    val smooth = 0.03
    for (height <- ArraySeq(1700.0, 2600.0, 3500.0)) {
      val dip = Math.toDegrees(Math.acos(6.36e6 / (6.36e6 + height)))
      def off(elevations: ArraySeq[Double]): Double = {
        val ways = for (elevation <- elevations; azimuth <- ArraySeq.range(3, 360, 5)) yield towards(azimuth, elevation - dip)
        val mirrored = cloudy.radiance(ways, height, smooth).map(luminance)
        val seen = cloudy.behind(Pga3dPoint(0, height, 0), ways).map(luminance)
        mirrored.zip(seen).map((a, b) => Math.abs(Math.log(a / b))).sum / ways.size
      }
      val (under, over) = (off(ArraySeq(-60, -40, -25, -15, -8, -4)), off(ArraySeq(2, 5, 10, 20)))
      val lines = for (azimuth <- ArraySeq.range(3, 360, 5)) yield {
        val Seq(a, b, c, d) = cloudy.radiance(ArraySeq(-0.15, -0.05, 0.05, 0.15).map(up => towards(azimuth, up - dip)), height, smooth).map(luminance): @unchecked
        Math.log(c / b) - 0.5 * (Math.log(b / a) + Math.log(d / c))
      }
      val line = Math.abs(lines.sum / lines.size)
      info(f"$height%.0f m: off by ${100 * under}%.1f %% under the horizon and ${100 * over}%.1f %% over it, a step of ${100 * line}%.1f %% at it")
      assert(under < 0.08 && over < 0.01 && line < 0.05)
    }
  }

  cloudyTest("a thing sinks in a cloud by its distance, as by the density of the look") { cloudy =>
    val eye = inside(cloudy, height = 1600)
    val metres = ArraySeq(2.0, 5, 10, 20, 40, 80, 160, 320, 640)
    for (direction <- ArraySeq(towards(0, 0), towards(137, 20), towards(250, -35))) {
      val left = cloudy.leftFrom(eye, metres.map(far => (direction, far)))
      info(left.map(share => f"$share%.3f").mkString(" "))
      for (i <- 1 until left.size) assert(left(i) <= left(i - 1) + 1e-3, s"$direction $left")
      val (thinnest, thickest) = (0.15 * 0.05, 1.7 * 0.05)
      for ((share, far) <- left.zip(metres) if far <= 40) assert(share > Math.exp(-thickest * far) - 0.03 && share < Math.exp(-thinnest * far) + 0.03, s"$far m: $share")
      assert(left.last < 0.01)
    }
  }

  cloudyTest("clouds hide the ground from who is over them as much as they are seen there, and a thing over them not at all") { cloudy =>
    val eye = Pga3dPoint(0, 3200, 0)
    val down = for (azimuth <- ArraySeq.range(0, 360, 10); elevation <- ArraySeq(-80, -60, -40)) yield towards(azimuth, elevation)
    val ground = cloudy.leftFrom(eye, down.map(way => (way, eye.y / -way.y)))
    val over = cloudy.leftFrom(eye, down.map(way => (way, (eye.y - top - 150) / -way.y)))
    val clear = cloudy.leftFrom(Pga3dPoint(0, 3200, 0), down.map(way => (way, 10.0)))
    assert(over.forall(_ > 0.75) && clear.forall(_ > 0.99), over.min)
    // the cover is 0.6 straight down, and more aslant
    val hidden = ground.count(_ < 0.1) / ground.size.toDouble
    val free = ground.count(_ > 0.6) / ground.size.toDouble
    info(f"hidden $hidden%.2f, free $free%.2f")
    assert(hidden > 0.4 && free > 0.08)
  }

  cloudyTest("the shadow on the ground is the same wherever the eye is, and over the clouds there is none") { cloudy =>
    def shadow(height: Double, of: Double): ArraySeq[Double] = {
      cloudy.cloudy.forgetViews()
      cloudy.throughFrom(places.map(place => Pga3dPoint(place.x, of, place.z)), height)
    }
    val below = shadow(height = 0, of = 0)
    assert(below.count(_ < 0.5) > 400)
    for (height <- ArraySeq(1000, 1750, 3000)) assert(shadow(height, of = 0).zip(below).forall((a, b) => Math.abs(a - b) < 0.02), height)
    assert(shadow(height = 1750, of = top + 1).forall(_ == 1))
    // higher up fewer of them are over a place
    val open = ArraySeq(base, 1500, 1700, 1900, 2100).map(of => shadow(height = 1750, of).sum / places.size)
    info(open.map(share => f"$share%.2f").mkString(" "))
    for (i <- 1 until open.size) assert(open(i) > open(i - 1))
  }

  cloudyTest("three displays of one eye see the same as one eye without them, and two eyes of a list each their own") { cloudy =>
    val at = Pga3dPoint(0, 2250, 0)
    def cockpit(at: Pga3dPoint) = TestCameras.cockpit(Pga3dTranslator.addVector(at - Pga3dPoint(0, 0, 0)).toMotor, 1280, 720)
    val ahead = for (azimuth <- ArraySeq.range(90, 270, 3); elevation <- ArraySeq(-30, -12, 2)) yield towards(azimuth, elevation)
    val fine = cloudy.behind(ArraySeq(cockpit(at)), ahead).head.map(luminance)
    // the coarse table of all directions, by an eye that looks away
    val away = cloudy.behind(ArraySeq(TestCameras.at(at)), ahead).head.map(luminance)
    val differ = fine.zip(away).map((a, b) => Math.abs(a / b - 1)).sum / fine.size
    val most = fine.zip(away).map((a, b) => Math.abs(a / b - 1)).max
    info(f"fine and coarse: ${100 * differ}%.1f %%, ${100 * most}%.1f %% at most, of ${fine.min}%.0f to ${fine.max}%.0f cd/m2")
    assert(differ < 0.05 && most > 0.01)
    // neighbours over a seam and away from it are as near to each other
    val line = cloudy.behind(ArraySeq(cockpit(at)), ArraySeq.tabulate(1500)(i => towards(105 + 0.1 * i, -12))).head.map(luminance)
    val steps = (1 until line.size).map(i => Math.abs(Math.log(line(i) / line(i - 1))))
    info(f"from a tenth of a degree to the next ${100 * steps.max}%.1f %% at most, over the seams ${100 * steps.slice(1, 3).max}%.1f %%")
    assert(steps.max < 0.2, steps.max)

    val aside = cockpit(at + Pga3dVector(60, 0, 0))
    val both = cloudy.behind(ArraySeq(cockpit(at), aside), ahead)
    assert(both(0).map(luminance).zip(fine).forall((a, b) => Math.abs(a / b - 1) < 0.02))
    assert(both(0) != both(1))
  }

  cloudyTest("no line at the horizontal, where two pictures of far clouds meet", cover = 0.4, CloudsDetail()) { cloudy =>
    assume(!device.physical.driver.startsWith("llvmpipe"), "it draws clouds for minutes")
    val elevations = ArraySeq.tabulate(81)(i => (i - 40) * 0.01)
    for (height <- ArraySeq(800, 1500, 2500)) {
      cloudy.cloudy.forgetViews()
      val rows = for (azimuth <- ArraySeq.range(0, 360, 4)) yield cloudy.behind(Pga3dPoint(0, height, 0), elevations.map(towards(azimuth, _))).map(luminance)
      // from a hundredth of a degree to the next, in the mean of all sides
      val steps = for (i <- 1 until elevations.size) yield rows.map(row => Math.abs(Math.log(row(i) / row(i - 1)))).sum / rows.size
      val (there, usual) = (steps.slice(37, 43).max, steps.sorted.apply(steps.size / 2))
      info(f"at $height m: ${100 * there}%.2f %% at the horizontal, ${100 * usual}%.2f %% in the median, ${100 * steps.max}%.2f %% at most")
      // with a line there it was 4 times the median
      assert(there < 2 * Math.max(usual, 0.002), height)
    }
  }

  cloudyTest("a surface mirrors what the eye sees there, near clouds and far ones, up to the fineness of a picture of a quarter") { cloudy =>
    val upwards = for (elevation <- ArraySeq(3, 8, 20, 40, 70); azimuth <- 7 until 360 by 15) yield towards(azimuth, elevation)
    // under them, at the rim of one
    for (eye <- ArraySeq(Pga3dPoint(0, 800, 0), Pga3dPoint(3900, 1650, 600))) {
      val seen = cloudy.behind(eye, upwards).map(luminance)
      val mirrored = cloudy.radianceFrom(upwards, eye).map(luminance)
      val differ = seen.zip(mirrored).map((a, b) => Math.abs(Math.log(a / b)))
      info(f"at ${eye.y}%.0f m, ${seen.min}%.0f to ${seen.max}%.0f cd/m2: ${100 * differ.sum / differ.size}%.1f %% in the mean")
      assert(differ.sum / differ.size < 0.08, eye)
    }
  }

  cloudyTest("near clouds are computed for who is near them alone, and once for all that a frame asks") { cloudy =>
    cloudy.behind(Pga3dPoint(0, 400, 0), around)
    assert(!device.lifetimes.live.exists(made => made.label.startsWith("clouds/near") || made.label == "clouds/lower"))
    cloudy.cloudy.forgetViews()
    cloudy.behind(Pga3dPoint(0, 600, 0), around)
    val at = TestCameras.at(Pga3dPoint(0, 600, 0))
    def tables: Int = device.lifetimes.live.count(_.label.startsWith("clouds/near/whole"))
    // a frame asks for the scene, for stars, for smoke
    cloudy.behind(ArraySeq(at, at, at), around)
    assert(tables == 1)
    cloudy.behind(ArraySeq(at, TestCameras.at(Pga3dPoint(5, 600, 0))), around)
    assert(tables == 2)
  }
}
