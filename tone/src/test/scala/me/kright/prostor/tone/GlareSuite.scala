package me.kright.prostor.tone

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.tone.PaintedPictures.{grey, paint}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class GlareSuite extends VulkanGlslSuite {
  private val black = grey(0)
  /** by day, so that colours are not lost to the rods */
  private val exposure = 1e-7

  /** `fovY` radians high */
  private def display(width: Int, height: Int, fovY: Double = 1.0): Viewpoint = {
    val camera = Camera(Pga3dMotor.id, fovY, aspect = width.toDouble / height)
    Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, 0, 0, width, height)))
  }

  private def groupAt(viewpoint: Viewpoint, x: Int, y: Int): ViewGroup = viewpoint.groups.find(_.contains(x, y)).get

  /** of the middle of a pixel */
  private def directionOf(viewpoint: Viewpoint, x: Int, y: Int): Pga3dVector = {
    val group = groupAt(viewpoint, x, y)
    group.cameras(0).towards((x + 0.5 - group.x) / group.width, (y + 0.5 - group.y) / group.height)
  }

  private def steradiansOf(viewpoint: Viewpoint, x: Int, y: Int): Double = {
    val group = groupAt(viewpoint, x, y)
    val window = group.cameras(0).window
    window.width / group.width * window.height / group.height / Math.pow(directionOf(viewpoint, x, y).norm, 3)
  }

  private def angleBetween(a: Pga3dVector, b: Pga3dVector): Double =
    2 * Math.atan2((a.normalizedByNorm - b.normalizedByNorm).norm, (a.normalizedByNorm + b.normalizedByNorm).norm)

  private def sizeOf(viewpoint: Viewpoint): (width: Int, height: Int) =
    (viewpoint.groups.map(group => group.x + group.width).max, viewpoint.groups.map(_.height).max)

  /** what the tone has made of `color`, as numbers from 0 to 1 */
  private def shown(scope: CloseableScope, viewpoint: Viewpoint, glare: Glare | Null, exposure: Double = this.exposure)(color: (Int, Int) => Seq[Double])(using VulkanDevice): Array[Float] = {
    val size = sizeOf(viewpoint)
    val picture = scope(new HdrPicture("test", size.width, size.height, samples = 1))
    picture.exposure = exposure
    paint(picture)(color)
    val shown = PaintedPictures.shownOf(scope, picture, VulkanFormat.Rgba32Float)
    val tone = scope(new EyeTone(glsl, glare))
    device.queue.run("test/glare") { list =>
      if (glare != null) glare.draw(list, viewpoint, picture)
      tone.draw(list, picture, shown)
    }
    PaintedPictures.floatsOf(shown.whole)
  }

  /** the light of each pixel after the glare, of white; for greys */
  private def seen(scope: CloseableScope, viewpoint: Viewpoint, strength: Double = 1)(color: (Int, Int) => Seq[Double])(using VulkanDevice): (Int, Int) => Double = {
    val glare = scope(new Glare(glsl))
    glare.strength = strength
    val texels = shown(scope, viewpoint, glare)(color)
    val width = sizeOf(viewpoint).width
    (x, y) => ReferenceEyeTone.light(SrgbCurve.toLinear(texels((y * width + x) * 4 + 1)))
  }

  private def lamp(lampX: Int, lampY: Int, light: Double)(x: Int, y: Int): Seq[Double] = if (x == lampX && y == lampY) grey(light) else black

  for ((width, height, fovY) <- ArraySeq((1280, 800, 1.0), (640, 400, 1.0), (320, 200, 0.6), (640, 640, 1.6))) {
    deviceTest(s"the veil of a lamp of one pixel is that of the CIE up to 20 degrees: $width x $height pixels, $fovY high") {
      withScope { scope =>
        val viewpoint = display(width, height, fovY)
        val (lampX, lampY) = (width / 2, height / 2)
        val lampAt = directionOf(viewpoint, lampX, lampY)
        val places = for (light <- ArraySeq(30.0, 1e3, 5e4, 2e6); halo = seen(scope, viewpoint)(lamp(lampX, lampY, light));
                          (stepX, stepY) <- ArraySeq((1.0, 0.0), (0.7, 0.7), (0.0, -1.0), (-0.9, 0.4)); i <- 0 until 40;
                          distance = 5 * Math.pow(1.2, i); x = lampX + (stepX * distance).toInt; y = lampY + (stepY * distance).toInt
                          if x > width / 8 && y > height / 8 && x < width * 7 / 8 && y < height * 7 / 8;
                          angle = angleBetween(lampAt, directionOf(viewpoint, x, y))
                          if angle < Math.toRadians(20) && halo(x, y) < 0.6 && halo(x, y) > 1e-3)
          yield {
            val lux = (light - 1) * steradiansOf(viewpoint, lampX, lampY)
            (distance, halo(x, y) / (EyeGlare().perLux(angle) * lux))
          }

        val (near, far) = places.partition(_(0) < 16)
        def band(ratios: Seq[(Double, Double)]): String = f"${ratios.map(_(1)).min}%.2f to ${ratios.map(_(1)).max}%.2f of ${ratios.size} places"
        info(s"nearer than 16 pixels ${band(near)}, farther ${band(far)}")
        assert(near.size >= 16 && near.forall(it => it(1) > 0.65 && it(1) < 1.45))
        assert(far.size >= 16 && far.forall(it => it(1) > 0.75 && it(1) < 1.25))
      }
    }
  }

  deviceTest("in a black night a halo has the colours that cones see in its lamp; what is as dim and no halo has none") {
    withScope { scope =>
      val nitsOfWhite = 0.005
      val orange = Seq(1.0, 0.3, 0.05)

      def bluePerRed(light: Seq[Double]): Double = light(2) / light(0)

      for (light <- ArraySeq(20.0, 100.0, 1000.0)) {
        val texels = shown(scope, display(640, 400), scope(new Glare(glsl)), exposure = 1 / nitsOfWhite) { (x, y) =>
          if (x == 320 && y == 200) orange.map(_ * light) else if (x > 500) orange.map(_ * 0.05) else black
        }

        def lightAt(x: Int, y: Int): Seq[Double] =
          texels.slice((y * 640 + x) * 4, (y * 640 + x) * 4 + 3).toSeq.map(it => ReferenceEyeTone.light(SrgbCurve.toLinear(it)))

        val seen = ReferenceEyeTone.byRodsAndCones(orange, nits = ReferenceEyeTone.luminance(orange) * light * nitsOfWhite)
        val halos = ArraySeq((326, 200), (320, 208), (312, 194)).map(lightAt(_, _)).filter(_.max < 0.6)
        info(f"a lamp of $light%.0f whites: blue to red ${bluePerRed(seen)}%.3f, in its halo ${halos.map(it => f"${bluePerRed(it)}%.3f").mkString(", ")}, far from it ${bluePerRed(lightAt(600, 20))}%.2f")
        assert(halos.nonEmpty && halos.forall(it => Math.abs(bluePerRed(it) / bluePerRed(seen) - 1) < 0.05))
        assert(bluePerRed(lightAt(600, 20)) > 1)
      }
    }
  }

  deviceTest("a halo is as wide in degrees at any field of view, resolution and strength") {
    withScope { scope =>
      val lampRadius = Math.toRadians(0.25)
      val (yaw, pitch) = (0.03, 0.02)
      val towardsLamp = Pga3dVector(Math.sin(yaw), Math.sin(pitch), 1).normalizedByNorm

      /** degrees from the lamp to where its halo has fallen to each brightness */
      def widths(fovDegrees: Double, height: Int, strength: Double, levels: ArraySeq[Double]): ArraySeq[Double] = {
        val viewpoint = display(height * 8 / 5, height, Math.toRadians(fovDegrees))
        val group = viewpoint.groups(0)

        def coverage(x: Int, y: Int): Double = {
          val parts = for (i <- 0 until 8; j <- 0 until 8) yield
            angleBetween(towardsLamp, group.cameras(0).towards((x + (i + 0.5) / 8) / group.width, (y + (j + 0.5) / 8) / group.height)) < lampRadius
          parts.count(identity) / 64.0
        }

        val halo = seen(scope, viewpoint, strength) { (x, y) =>
          if (angleBetween(towardsLamp, directionOf(viewpoint, x, y)) > 2 * lampRadius) black else grey(200 * coverage(x, y))
        }
        val lampY = (0 until height).minBy(y => (0 until group.width).map(x => angleBetween(towardsLamp, directionOf(viewpoint, x, y))).min)
        val row = (0 until group.width).filter(x => directionOf(viewpoint, x, lampY).normalizedByNorm.x > towardsLamp.x)
          .map(x => (Math.toDegrees(angleBetween(towardsLamp, directionOf(viewpoint, x, lampY))), halo(x, lampY)))
          .filter(_(0) > 1.2 * Math.toDegrees(lampRadius)).sortBy(_(0))
        levels.map { level =>
          val after = row.indexWhere(_(1) < level)
          val ((near, brighter), (far, darker)) = (row(after - 1), row(after))
          near + (far - near) * Math.log(brighter / level) / Math.log(brighter / darker)
        }
      }

      for ((strength, levels) <- ArraySeq((1.0, ArraySeq(0.5, 0.1, 0.03)), (10.0, ArraySeq(2.0, 0.5, 0.2)), (100.0, ArraySeq(10.0, 4.0, 2.0)))) {
        val all = for (fov <- ArraySeq(60.0, 30.0); height <- ArraySeq(400, 800)) yield widths(fov, height, strength, levels)
        for ((level, i) <- levels.zipWithIndex) {
          val ofLevel = all.map(_(i))
          info(f"strength $strength%.0f, $level%.2f of white at ${ofLevel.map(it => f"$it%.2f").mkString(", ")} degrees")
          assert(ofLevel.max / ofLevel.min < 1.15 && ofLevel.max > 2 * Math.toDegrees(lampRadius))
        }
      }
    }
  }

  deviceTest("a halo is as many times brighter as it is stronger; no strength makes what is over white darker than white") {
    withScope { scope =>
      val viewpoint = display(320, 200)
      val lights = ArraySeq(1.01, 1.3, 2.0, 40.0, 3000.0)
      def painted(x: Int, y: Int): Seq[Double] = if (y == 100 && x % 60 == 30) lamp(x, y, lights(x / 60 min 4))(x, y) else black
      val ofEye = seen(scope, viewpoint)(painted)
      for (strength <- ArraySeq(0.01, 0.3, 1.05, 3.0, 10.0, 100.0)) {
        val halo = seen(scope, viewpoint, strength)(painted)
        for (x <- 5 until 320 by 10; y <- 5 until 200 by 10) {
          val brighter = halo(x, y) / (strength * ofEye(x, y))
          assert(Math.abs(brighter - 1) < 0.01 || halo(x, y) > 20, s"$strength at $x, $y: $brighter")
        }
        for (x <- 30 until 300 by 60) assert(halo(x, 100) > 0.999, s"$strength, a lamp of ${lights(x / 60)}")
      }
    }
  }

  deviceTest("light is kept while a lamp has any over white to give; above that a halo still grows with the strength, out of nothing") {
    withScope { scope =>
      val viewpoint = display(640, 400)
      val light = 100.0

      def sums(strength: Double): (lamp: Double, halo: Double) = {
        val after = seen(scope, viewpoint, strength)(lamp(320, 200, light))
        val all = (for (y <- 0 until 400; x <- 0 until 640) yield after(x, y) * steradiansOf(viewpoint, x, y)).sum / steradiansOf(viewpoint, 320, 200) / light
        (after(320, 200) / light, all - after(320, 200) / light)
      }

      val ofEye = sums(1)
      for (strength <- ArraySeq(0.0, 0.1, 0.5, 2.0)) {
        val (left, halo) = sums(strength)
        assert(left + halo > 0.93 && left + halo < 1.002, s"at $strength")
        assert(Math.abs(halo - strength * ofEye.halo) < 0.01, s"at $strength")
      }
      val gone = ArraySeq(4.0, 10.0).map(sums)
      info(f"in the pixel of a lamp ${ofEye.lamp}%.3f of its light, at 4 and 10 ${gone.map(it => f"${it.lamp}%.3f").mkString(", ")}; around it ${ofEye.halo}%.3f, ${gone.map(it => f"${it.halo}%.3f").mkString(", ")}")
      for ((strength, sum) <- ArraySeq(4.0, 10.0).zip(gone)) assert(Math.abs(sum.halo / (strength * ofEye.halo) - 1) < 0.02 && sum.lamp + sum.halo > 1.05)
    }
  }

  displaysTest("glare moves light and makes none: what a lamp loses is found around it, but for what falls out of the picture") {
    withScope { scope =>
      for ((viewpoint, lampX, lampY) <- ArraySeq((display(640, 400), 320, 200), (display(640, 400), 100, 77), (TestCameras.cockpit(Pga3dMotor.id, 320, 200), 480, 100),
        (TestCameras.cockpit(Pga3dMotor.id, 320, 200), 319, 60))) {
        val light = 100.0
        val after = seen(scope, viewpoint)(lamp(lampX, lampY, light))
        val size = sizeOf(viewpoint)
        val sum = (for (y <- 0 until size.height; x <- 0 until size.width) yield after(x, y) * steradiansOf(viewpoint, x, y)).sum
        val left = sum / (light * steradiansOf(viewpoint, lampX, lampY))
        info(f"left in the picture: $left%.4f, in the pixel of the lamp ${after(lampX, lampY) / light}%.2f")
        assert(left > 0.95 && left < 1.002)
        assert(after(lampX, lampY) < 0.9 * light)
      }
    }
  }

  deviceTest("a lamp that moves by parts of a pixel does not flicker: its veil goes on smoothly") {
    withScope { scope =>
      val viewpoint = display(640, 400)
      val light = 3000.0
      val steps = 32
      val halos = (0 to steps).map { step =>
        val lampX = 300 + step / 8.0
        val share = lampX - Math.floor(lampX)
        val halo = seen(scope, viewpoint) { (x, y) =>
          if (y != 200) black else if (x == lampX.toInt) grey(light * (1 - share)) else if (x == lampX.toInt + 1) grey(light * share) else black
        }
        ArraySeq((300, 160), (360, 200), (340, 240), (200, 120)).map(halo(_, _))
      }
      for (place <- halos(0).indices) {
        val ofPlace = halos.map(_(place))
        val steepest = ofPlace.zip(ofPlace.drop(1)).map((before, after) => Math.abs(after / before - 1)).max
        info(f"at place $place an eighth of a pixel changes the veil by $steepest%.4f at most")
        assert(steepest < 0.015)
      }
    }
  }

  deviceTest("a glare is an angle: a lamp of the same size and light has the same veil at half the resolution") {
    withScope { scope =>
      val coarse = seen(scope, display(480, 300))((x, y) => if (x / 2 == 120 && y / 2 == 75) grey(500) else black)
      val fine = seen(scope, display(960, 600))((x, y) => if (x / 4 == 120 && y / 4 == 75) grey(500) else black)
      val ratios = for (x <- 40 until 440 by 20; y <- 30 until 270 by 20 if Math.hypot(x - 241, y - 151) > 16) yield
        (0 to 1).flatMap(i => (0 to 1).map(j => fine(2 * x + i, 2 * y + j))).sum / 4 / coarse(x, y)
      info(f"${ratios.min}%.3f to ${ratios.max}%.3f")
      assert(ratios.forall(ratio => ratio > 0.85 && ratio < 1.15))
    }
  }

  displaysTest("the halo of a lamp at the seam of two of three displays goes over it without a step") {
    withScope { scope =>
      val width = 480
      val viewpoint = TestCameras.cockpit(Pga3dMotor.id, width, 300)
      for ((lampX, seam) <- ArraySeq((width - 12, width), (width + 3, width), (2 * width + 20, 2 * width))) {
        val halo = seen(scope, viewpoint)(lamp(lampX, 150, 5000))
        for (y <- 60 until 240 if Math.abs(y - 150) > 8) {
          val (before, left, right, after) = (halo(seam - 2, y), halo(seam - 1, y), halo(seam, y), halo(seam + 1, y))
          val step = Math.abs(SrgbCurve.fromLinear(Math.min(right, 1)) - SrgbCurve.fromLinear(Math.min(left, 1))) * 255
          val slope = (Math.abs(left - before) max Math.abs(after - right)) / Math.min(left, right)
          assert(step <= 0.5 + 255 * slope * SrgbCurve.fromLinear(Math.min(left, 1)) * 2, s"at row $y of the seam $seam: $before $left | $right $after")
        }
      }
    }
  }

  deviceTest("where nothing is over white a picture is the same bit for bit; where a lamp is, it is not") {
    withScope { scope =>
      val viewpoint = display(64, 40)
      val dim = (x: Int, y: Int) => Seq(x / 64.0, y / 40.0, 1.0)
      val bright = (x: Int, y: Int) => if (x == 30 && y == 20) grey(50) else dim(x, y)
      val glare = scope(new Glare(glsl))
      assert(shown(scope, viewpoint, glare)(dim).sameElements(shown(scope, viewpoint, glare = null)(dim)))
      assert(!shown(scope, viewpoint, glare)(bright).sameElements(shown(scope, viewpoint, glare = null)(bright)))
    }
  }

  for (strength <- ArraySeq(1.0, 1e-300, 0.1, 10.0, 100.0)) deviceTest(s"NaN and infinity do not spread: all around them is as if they were black; two runs are equal bit for bit; strength $strength") {
    withScope { scope =>
      def glare: Glare = {
        val made = scope(new Glare(glsl))
        made.strength = strength
        made
      }

      val viewpoint = display(64, 40)
      val broken = Seq((3, 3), (20, 20), (63, 39))
      val brokenColors = Seq(Seq(Double.NaN, 5.0, 5.0), Seq(5.0, Double.PositiveInfinity, 5.0), Seq(5.0, 5.0, Double.NegativeInfinity))
      val brightestOfHalf = grey(65504 * 64.0)
      def colors(ofBroken: Int => Seq[Double])(x: Int, y: Int): Seq[Double] = {
        val i = broken.indexOf((x, y))
        if (i >= 0) ofBroken(i) else if (x / 8 == 5) brightestOfHalf else if (x == 22 && y == 20) grey(3) else grey(0.2)
      }

      val first = shown(scope, viewpoint, glare)(colors(brokenColors))
      val asBlack = shown(scope, viewpoint, glare)(colors(_ => black))
      for (y <- 0 until 40; x <- 0 until 64) {
        val at = (y * 64 + x) * 4
        val rgb = first.slice(at, at + 3).toSeq
        assert(rgb == (if (broken.contains((x, y))) Seq(1f, 0f, 1f) else asBlack.slice(at, at + 3).toSeq), s"$x, $y")
        assert(rgb.forall(value => value >= 0 && value <= 1.0001), s"$x, $y")
      }
      assert(first.sameElements(shown(scope, viewpoint, glare)(colors(brokenColors))))
    }
  }

  deviceTest("in a window of a few pixels a lamp has a halo as in any other") {
    withScope { scope =>
      for ((width, height) <- ArraySeq((1, 1), (2, 1), (3, 3), (4, 2), (5, 7))) {
        val lit = shown(scope, display(width, height), scope(new Glare(glsl)))(lamp(0, 0, 20))
        assert(lit.forall(value => value >= 0 && value <= 1.0001) && lit(1) > 0.9, s"$width x $height")
        if (width > 1) assert(lit(4 + 1) > 0.02, s"$width x $height")
      }
    }
  }

  deviceTest("each eye has the halo of what it sees") {
    withScope { scope =>
      val viewpoint = TestCameras.headset(96, 96)
      val picture = scope(new HdrPicture("test", 96, 96, layers = 2, samples = 1))
      picture.exposure = exposure
      paint(picture, layer = 0)(lamp(48, 48, 3000))
      paint(picture, layer = 1)((x, y) => black)
      val shown = PaintedPictures.shownOf(scope, picture)
      val glare = scope(new Glare(glsl))
      val tone = scope(new EyeTone(glsl, glare))
      device.queue.run("test/eyes") { list =>
        glare.draw(list, viewpoint, picture)
        tone.draw(list, picture, shown)
      }
      assert(VulkanTestPixels.of(shown.view(layers = 0 to 0)).rgba(56, 48)(1) > 20)
      val right = VulkanTestPixels.of(shown.view(layers = 1 to 1))
      assert(right.all.forall(it => right.rgba(it.x, it.y).take(3) == Seq(0, 0, 0)))
    }
  }

  deviceTest("a glare of no strength leaves the picture as a tone without it does; at 1 again, it is as before, and near 0 it is near none") {
    withScope { scope =>
      val viewpoint = display(64, 40)
      val glare = scope(new Glare(glsl))
      val lit = lamp(30, 20, 50)
      val on = shown(scope, viewpoint, glare)(lit)
      glare.strength = 0
      assert(shown(scope, viewpoint, glare)(lit).sameElements(shown(scope, viewpoint, glare = null)(lit)))
      val none = shown(scope, viewpoint, glare = null)(lit)
      glare.strength = 1e-3
      assert(shown(scope, viewpoint, glare)(lit).zip(none).forall((some, no) => Math.abs(some - no) < 2.0 / 255))
      glare.strength = 1
      assert(shown(scope, viewpoint, glare)(lit).sameElements(on) && !on.sameElements(none))
    }
  }

  deviceTest("another eye between two frames: the halo is that of a glare made with it, wider in an old one, and no image is made anew") {
    withScope { scope =>
      val viewpoint = display(320, 200)
      val lit = lamp(160, 100, 3000)
      val glare = scope(new Glare(glsl))
      val young = shown(scope, viewpoint, glare)(lit)

      def images: Seq[String] = device.lifetimes.live.collect { case image: VulkanImage if image.label.startsWith("glare") => image.label }.toSeq
      for (eye <- Seq(EyeGlare(age = 80), EyeGlare(pigmentation = 0), EyeGlare(age = 10, pigmentation = 1.2))) {
        val before = images
        glare.eye = eye
        val changed = shown(scope, viewpoint, glare)(lit)
        assert(before.nonEmpty && images == before)
        assert(!changed.sameElements(young) && changed.sameElements(shown(scope, viewpoint, scope(new Glare(glsl, eye)))(lit)))
      }

      glare.eye = EyeGlare(age = 80)
      val old = shown(scope, viewpoint, glare)(lit)
      val aside = (100 * 320 + 260) * 4 + 1
      assert(SrgbCurve.toLinear(old(aside)) > 1.5 * SrgbCurve.toLinear(young(aside)))
      glare.eye = EyeGlare()
      assert(shown(scope, viewpoint, glare)(lit).sameElements(young))
    }
  }

  deviceTest("a strength below 0, above 100 or not a number is refused by name and changes nothing") {
    withScope { scope =>
      val glare = scope(new Glare(glsl))
      glare.strength = 100
      for (wrong <- ArraySeq(-1e-9, 100.1, Double.NaN, Double.PositiveInfinity)) {
        val message = intercept[IllegalArgumentException](glare.strength = wrong).getMessage.nn
        assert(message.contains("strength of a glare") && message.contains(wrong.toString))
      }
      assert(glare.strength == 100)
    }
  }

  displaysTest("only what the screen of a lamp cannot show is in the halo: ten times white shines on sRGB, not on HDR; each display has a limit of its own") {
    withScope { scope =>
      val viewpoint = TestCameras.cockpit(Pga3dMotor.id, 64, 64)
      val (sdr, hdr) = (Screen(peak = Screen.paper), Screen(VulkanSignal.Hdr10, peak = 12 * Screen.paper))
      val picture = PaintedPictures.pictureOf(scope, 192, ArraySeq.tabulate(192 * 64)(i => if (i % 192 % 64 / 4 == 8 && i / 192 / 4 == 8) grey(10) else black))
      picture.exposure = exposure
      val glare = scope(new Glare(glsl))
      val tone = scope(new EyeTone(glsl, glare))

      /** cd/m² that come of a lamp into the pixels beside it, on each display */
      def halos(screens: Screen*): Seq[Double] = {
        val shown = scope(new VulkanImage(VulkanImageInfo("shown", VulkanFormat.Rgba32Float, 64, 64, target = true)))
        (0 until 3).map { i =>
          device.queue.run("test/limits") { list =>
            tone.prepare(list, viewpoint, picture, screens.to(ArraySeq))
            tone.drawPart(list, picture, shown, x = 64 * i, y = 0, screens(i % screens.size))
          }
          val sent = PaintedPictures.floatsOf(shown.whole).slice((34 * 64 + 40) * 4, (34 * 64 + 40) * 4 + 3).map(_.toDouble)
          ReferenceScreen.nits(screens(i % screens.size), sent.toSeq)(1)
        }
      }

      val zero = halos(hdr).head
      assert(halos(hdr) == Seq(zero, zero, zero) && zero < 1e-3)
      assert(halos(sdr).forall(_ > 0.5) && halos(sdr, sdr, sdr) == halos(sdr))
      // the middle one alone sends light over the seams, too little of it to be seen here
      val Seq(left, middle, right) = halos(hdr, sdr, hdr): @unchecked
      assert(middle > 0.5 && left < 0.2 * middle && right < 0.2 * middle && left > zero)
      assert(halos(sdr.copy(white = Screen.paper / 12)).max < 1e-3)
      assert(intercept[IllegalArgumentException](halos(sdr, hdr)).getMessage.nn.contains("3 displays is given 2 screens"))
    }
  }

  deviceTest("refused by name: a picture whose glare is not drawn") {
    withScope { scope =>
      val glare = scope(new Glare(glsl))
      val tone = scope(new EyeTone(glsl, glare))
      val picture = scope(new HdrPicture("forgotten", 16, 16, samples = 1))
      val shown = PaintedPictures.shownOf(scope, picture)
      val refused = intercept[IllegalStateException](device.queue.run("test/forgotten")(tone.draw(_, picture, shown)))
      assert(refused.getMessage.nn.contains("forgotten"))
    }
  }
}
