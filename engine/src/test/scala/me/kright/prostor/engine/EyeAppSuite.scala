package me.kright.prostor.engine

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{Displays, Dot, Illuminance, Radiance, TestDots}
import me.kright.prostor.tone.{EyeAdaptation, LightColor}
import me.kright.prostor.sky.{EarthSky, Heavens}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** programs that see as an eye does, without a window */
class EyeAppSuite extends ProstorAppTests {
  private val wall = Dot(ProstorAppTests.straightAhead, radius = 2000, Dot.gray(200))

  /** what the middle of each of two displays shows in each frame, the green of 255; `nits` of the wall, `isJump` and who else has the turn by the number of the frame */
  private def shownWith(card: VulkanPhysicalDevice, frames: Int)(nits: Int => Double, isJump: Int => Boolean, isAfterFollow: Boolean = false,
                                                                turn: (ProstorApp, Int) => Unit = (_, _) => ()): Seq[(Int, Int)] =
    Using.resource(headlessApp(card, frames)) { app =>
      import app.given
      val eye = new AppEye(app)
      val pass = app.scope(new TestDots(app.glsl))
      app.addWindow(160, 90)
      val shown = Seq.newBuilder[(Int, Int)]
      while (app.nextFrame()) {
        val frame = app.frameNumber.toInt
        if (isJump(frame) && !isAfterFollow) eye.jump()
        eye.follow()
        if (isJump(frame) && isAfterFollow) eye.jump()
        turn(app, frame)
        val viewpoint = app.look(Pga3dMotor.id, Displays.fan(ArraySeq(-0.8, 0.0, 0.8), fovY = 0.5))
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, ArraySeq(wall.copy(nits = Dot.gray(nits(frame))))))
        shown += ((shownBy(app, 0).rgba(80, 45)(1), shownBy(app, 1).rgba(80, 45)(1)))
      }
      shown.result()
    }

  private val (noon, night) = (8000.0, 0.001)

  private def shownRight(nits: Double): Int = {
    val eye = new EyeAdaptation
    eye.nits = nits
    // as EyeTone shows a grey that the eye is used to; the night is seen by rods, a little darker
    Math.round(255 * SrgbCurve.fromLinear(eye.toneOf(nits))).toInt
  }

  private def isRight(shown: (Int, Int), nits: Double): Boolean =
    shown(0) == shown(1) && Math.abs(shown(0) - shownRight(nits)) <= (if (nits < 3) 12 else 1)

  cardTest("the first light is seen in the second frame, the dark in the third") { card =>
    for ((nits, frame) <- Seq((noon, 2), (3000.0, 2), (night, 3))) {
      val shown = shownWith(card, frames = 6)(_ => nits, isJump = _ => false)
      assert(shown.drop(frame - 1).forall(isRight(_, nits)), s"$nits: $shown, not ${shownRight(nits)}")
    }
  }

  cardTest("a view as even as the inside of a cloud, of one brightness, is white by a low sun and grey at noon, if clouds are asked to be white") { card =>
    def shown(sunHeight: Double, dayRise: Double): Int = {
      val sky = new EarthSky(Heavens(sun = Pga3dVector(Math.cos(sunHeight), Math.sin(sunHeight), 0), moon = null))
      Using.resource(headlessApp(card, frames = 4, start = AppSettings(eye = EyeSettings(dayRise = dayRise)), environment = sky)) { app =>
        import app.given
        val eye = new AppEye(app)
        val pass = app.scope(new TestDots(app.glsl))
        while (app.nextFrame()) {
          eye.follow()
          val viewpoint = app.look(Pga3dMotor.id)
          app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, ArraySeq(wall.copy(nits = Dot.gray(4500)))))
        }
        shownBy(app).rgba(80, 45)(1)
      }
    }
    val (low, noon) = (shown(sunHeight = 0.19, dayRise = 0.6), shown(sunHeight = 0.96, dayRise = 0.6))
    info(s"$low, $noon")
    assert(low > 180 && noon < 135 && shown(sunHeight = 0.19, dayRise = 0) < 121)
  }

  cardTest("a jump from a night to noon and back shows no frame that is white or black: what was shown stays until the new light is known; without it the eye takes seconds") { card =>
    for ((from, to, unknown) <- Seq((night, noon, 1), (noon, night, 2)); isAfterFollow <- Seq(false, true)) {
      val cut = 6


      def run(isJump: Int => Boolean): Seq[(Int, Int)] = shownWith(card, frames = 12)(frame => if (frame < cut) from else to, isJump, isAfterFollow)

      val shown = run(_ == cut)
      info(s"${shown.mkString(" ")}, right are ${shownRight(from)} and ${shownRight(to)}")
      val (before, after) = shown.splitAt(cut - 1 + unknown)
      assert(before.drop(3).forall(_ == shown(cut - 2)) && isRight(shown(cut - 2), from))
      assert(after.forall(isRight(_, to)))
      assert(!isRight(run(_ => false)(11), to))
    }
  }

  cardTest("who jumps in every frame, by a key held down, sees the new place all the same") { card =>
    for (isAfterFollow <- Seq(false, true)) {
      val shown = shownWith(card, frames = 16)(frame => if (frame < 6) night else noon, isJump = _ >= 6, isAfterFollow)
      info(shown.mkString(" "))
      assert(shown.drop(9).forall(isRight(_, noon)) && shown.slice(5, 9).forall(it => isRight(it, noon) || it == shown(4)))
    }
  }

  cardTest("who sits in the dark and looks at the sun outside sees it darker as the setting weighs the bright more; a change goes to the eye at its own speed") { card =>
    val outside = Dot(ProstorAppTests.straightAhead, radius = 26, Dot.gray(4000))
    val cabin = wall.copy(nits = Dot.gray(400))

    def shown(start: Double, next: Double): Seq[Int] = Using.resource(headlessApp(card, frames = 90, start = AppSettings(eye = EyeSettings(glare = 0, toLight = 0.2, slowWithin = 0, brightBias = start)))) { app =>
      import app.given
      val eye = new AppEye(app)
      val pass = app.scope(new TestDots(app.glsl))
      val middles = Seq.newBuilder[Int]
      while (app.nextFrame()) {
        eye.follow()
        val viewpoint = app.look(Pga3dMotor.id)
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, ArraySeq(cabin, outside)))
        middles += shownBy(app).rgba(80, 45)(1)
        if (app.frameNumber == 10) app.settings = app.settings.copy(eye = app.settings.eye.copy(brightBias = next))
      }
      middles.result()
    }

    val (byLogarithm, plain, changed) = (shown(0, 0), shown(1, 1), shown(0, 1))
    info(s"${byLogarithm.last} by 0, ${plain.last} by 1, ${changed.mkString(" ")} from one to the other")
    assert(byLogarithm.last > plain.last + 10)
    assert(changed.take(10) == byLogarithm.take(10) && Math.abs(changed.last - plain.last) <= 1)
    assert(changed.drop(9).zip(changed.drop(10)).forall((before, after) => after <= before && after > before - 3))
  }

  cardTest("clouds are less white by lower highlights, in the frame after the setting, with no pipeline made; the road stays to the bit") { card =>
    val (road, shaded, sunlit) = (Pga3dPoint(0, 0, 5), Pga3dPoint(2, 0, 5), Pga3dPoint(-2, 0, 5))
    val dots = ArraySeq(wall.copy(nits = Dot.gray(300)), Dot(road, radius = 14, Dot.gray(2000)), Dot(shaded, radius = 14, Dot.gray(11_500)), Dot(sunlit, radius = 14, Dot.gray(25_700)))
    Using.resource(headlessApp(card, frames = 6, start = AppSettings(eye = EyeSettings(glare = 0)))) { app =>
      import app.given
      val eye = new AppEye(app)
      val pass = app.scope(new TestDots(app.glsl))

      def turn(): (shaded: Int, road: Int, sunlit: Int) = {
        assert(app.nextFrame())
        eye.follow()
        app.exposure = 1.0 / 18_000
        val viewpoint = app.look(Pga3dMotor.id)
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, dots))
        val pixels = shownBy(app)
        (shaded = pixels.rgba(48, 45)(1), road = pixels.rgba(80, 45)(1), sunlit = pixels.rgba(112, 45)(1))
      }

      def pipelineCount: Int = app.device.lifetimes.live.collect { case program: VulkanProgram => program.pipelines.size }.sum

      turn()
      val (before, madeBefore) = (turn(), pipelineCount)
      app.settings = app.settings.copy(eye = app.settings.eye.copy(highlightsFrom = 0.3))
      val after = turn()
      info(s"$before, $after")
      assert(after.shaded < before.shaded - 10 && after.sunlit < before.sunlit - 10 && after.sunlit > after.shaded + 20)
      assert(after.road == before.road && pipelineCount == madeBefore)
    }
  }

  cardTest("a jump in a frame whose images are made anew shows the new picture, for there is no other") { card =>
    val shown = shownWith(card, frames = 9)(_ => noon, isJump = _ == 6, turn = (app, frame) => if (frame == 6) app.canvas.take(app.canvas.make(samples = 1)))
    assert(shown.drop(1).forall(isRight(_, noon)), shown)
  }

  /** what each of two displays shows after 40 frames */
  private def seen(card: VulkanPhysicalDevice, dots: ArraySeq[Dot]): Seq[VulkanTestPixels] = {
    Using.resource(headlessApp(card, frames = 40)) { app =>
      import app.given
      val eye = new AppEye(app)
      val pass = app.scope(new TestDots(app.glsl))
      app.addWindow(160, 90)
      while (app.nextFrame()) {
        eye.follow()
        val viewpoint = app.look(Pga3dMotor.id, Displays.fan(ArraySeq(-0.8, 0.0, 0.8), fovY = 0.5))
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, dots))
      }
      Seq(shownBy(app, window = 0), shownBy(app, window = 1))
    }
  }

  cardTest("the eye takes the glare, the pattern and the speeds of the settings in the frame that is drawn by them, and the halo of a lamp follows") { card =>
    val lamp = Dot(ProstorAppTests.straightAhead, radius = 6, Dot.gray(200_000))

    def shown(start: AppSettings, next: AppSettings): VulkanTestPixels = Using.resource(headlessApp(card, frames = 4, start = start)) { app =>
      import app.given
      val eye = new AppEye(app)
      val pass = app.scope(new TestDots(app.glsl))

      def ofEye: AppSettings =
        AppSettings(hidesBands = eye.tone.hidesBands, eye = EyeSettings(glare = eye.glare.strength, age = eye.glare.eye.age, pigmentation = eye.glare.eye.pigmentation, toLight = eye.adaptation.toLight, toDark = eye.adaptation.toDark, slowWithin = eye.adaptation.slowWithin, leastNits = eye.adaptation.leastNits,
          dayRise = eye.adaptation.dayRise, brightBias = eye.meter.brightBias, highlightsFrom = eye.tone.highlightsFrom, colorShare = eye.adaptation.colorShare, toColor = eye.adaptation.toColor))

      var frame = 0
      while (app.nextFrame()) {
        eye.follow()
        assert(ofEye == (if (frame < 2) start else next), s"in frame $frame")
        app.exposure = 1e-3
        val viewpoint = app.look(Pga3dMotor.id)
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, ArraySeq(lamp)))
        frame += 1
        if (frame == 2) app.settings = next
      }
      shownBy(app, window = 0)
    }

    val strong = AppSettings(hidesBands = true, eye = EyeSettings(glare = 10, age = 70, pigmentation = 1.2, toLight = 0.1, toDark = 9, slowWithin = 1, leastNits = 2, dayRise = 0.6, brightBias = 1, highlightsFrom = 0.3, colorShare = 0.7, toColor = 3))
    val none = AppSettings(eye = EyeSettings(glare = 0))
    val withHalo = shown(none, strong)
    assert(withHalo.bytes.sameElements(shown(strong, strong).bytes))
    assert(!withHalo.bytes.sameElements(shown(strong, none).bytes))
  }

  cardTest("a program that opens the eye as the night comes changes no number of the player") { card =>
    Using.resource(headlessApp(card, frames = 2, start = AppSettings(eye = EyeSettings(leastNits = 2)))) { app =>
      val eye = new AppEye(app)
      eye.leastShare = 0.25
      assert(app.nextFrame())
      eye.follow()
      assert(eye.adaptation.leastNits == 0.5 && app.settings.eye.leastNits == 2)
    }
  }

  cardTest("a white wall by a low sun is orange until the eye is asked to get used to the colour of light, then it comes to white; by a light that is known nothing is read") { card =>
    val sunlit = Radiance(400, 200, 60)

    /** red, green and blue of the wall in each of 10 frames, the settings change before the fourth */
    def shown(share: Double, isKnown: Boolean): (colors: Seq[Seq[Int]], readsColor: Boolean) = Using.resource(headlessApp(card, frames = 10)) { app =>
      import app.given
      val eye = new AppEye(app)
      if (isKnown) eye.light = LightColor.of(Illuminance(sunlit.r, sunlit.g, sunlit.b))
      val pass = app.scope(new TestDots(app.glsl))
      val colors = Seq.newBuilder[Seq[Int]]
      while (app.nextFrame()) {
        eye.follow()
        val viewpoint = app.look(Pga3dMotor.id)
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, ArraySeq(wall.copy(nits = sunlit))))
        colors += shownBy(app).rgba(80, 45).take(3)
        if (app.frameNumber == 3) app.settings = app.settings.copy(eye = app.settings.eye.copy(colorShare = share))
      }
      (colors.result(), eye.meter.readsColor)
    }

    val plain = shown(share = 0, isKnown = false)
    val orange = plain.colors.last
    assert(orange(0) > orange(2) + 60 && !plain.readsColor)
    val read = shown(share = 1, isKnown = false)
    val known = shown(share = 1, isKnown = true)
    val half = shown(share = 0.5, isKnown = false).colors.last
    info(s"$orange, by half $half, by the whole ${read.colors.last}")
    assert(read.colors.take(3) == plain.colors.take(3) && known.colors.take(3) == plain.colors.take(3))
    for (white <- Seq(read, known).map(_.colors.last)) assert(white.max - white.min <= 2)
    assert(half(0) < orange(0) && half(2) > orange(2) && half(0) > half(2) + 20)
    assert(read.readsColor && !known.readsColor)
  }

  cardTest("with a border the halo of a lamp that has just left the window stays, and is gone without; the size, the pixels and the exposure are the same") { card =>
    val half = Math.tan(0.5) * 160 / 90
    val lamp = Dot(Pga3dPoint(-5 * half * (1 + 2 * 8.0 / 160), 0, 5), radius = 4, Dot.gray(1e6))

    def shown(border: Int, dots: ArraySeq[Dot]): (pixels: VulkanTestPixels, ahead: Double, nits: Double) =
      Using.resource(headlessApp(card, frames = 4, start = AppSettings(samples = 1, border = border))) { app =>
        import app.given
        new AppEye(app)
        val pass = app.scope(new TestDots(app.glsl))
        while (app.nextFrame()) {
          app.exposure = 1e-3
          val viewpoint = app.look(Pga3dMotor.id, Displays.single(fovY = 1.0, aspect = 160.0 / 90))
          app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, dots))
        }
        assert(app.width == 160 && app.height == 90 && app.picture.width == 160 + 2 * border)
        (shownBy(app), app.pixel(80, 45).radiance.g, app.canvas.nits)
      }

    def brightest(dots: ArraySeq[Dot], border: Int): Int = {
      val (dark, lit) = (shown(border, dots.take(1)).pixels, shown(border, dots).pixels)
      lit.all.map(at => lit.rgba(at.x, at.y)(1) - dark.rgba(at.x, at.y)(1)).max
    }
    val near = Dot(ProstorAppTests.straightAhead, radius = 10, Dot.gray(200))
    assert(brightest(ArraySeq(near, lamp), border = 0) == 0 && brightest(ArraySeq(near, lamp), border = 16) > 20)
    assert(shown(border = 16, ArraySeq(near)).ahead > 100)
    val (without, bordered) = (shown(0, ArraySeq(wall)), shown(16, ArraySeq(wall)))
    assert(Math.abs(without.ahead / bordered.ahead - 1) < 1e-3 && Math.abs(without.nits / bordered.nits - 1) < 0.01, s"$without $bordered")
  }

  cardTest("a lamp that goes behind the frames of two monitors keeps its halo on both with a border, and takes it along without") { card =>
    val (width, distance) = (0.6, 0.7)
    val gap = 0.05

    /** the brightest that each monitor shows of a lamp which stands where a ruler laid over both has `x`, in metres from the middle of the frames */
    def halos(border: Int, x: Double): Seq[Int] = Using.resource(headlessApp(card, frames = 3, start = AppSettings(samples = 1, border = border))) { app =>
      import app.given
      app.addWindow(160, 90)
      new AppEye(app)
      val pass = app.scope(new TestDots(app.glsl))
      val lamp = Dot(Pga3dPoint(-10 * x, 0.2, 10 * distance), radius = 3, Dot.gray(1e6))
      while (app.nextFrame()) {
        app.exposure = 1e-3
        val viewpoint = app.look(Pga3dMotor.id, Displays.row(2, width, height = width * 9 / 16, distance, gap = gap))
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, ArraySeq(lamp)))
      }
      assert(app.width == 320 && app.height == 90 && app.canvas.shown.forall(_.info.width == 160))
      // a pixel from the frames, 20 rows away from the lamp
      Seq((159, shownBy(app, window = 0)), (0, shownBy(app, window = 1))).map((column, pixels) => pixels.rgba(column, 20)(1))
    }

    val hidden = ArraySeq(-0.25, -0.1, 0.0, 0.1, 0.25).map(_ * gap)
    for (x <- hidden) assert(halos(border = 0, x) == Seq(0, 0))
    val seen = (-0.7 * gap +: hidden :+ 0.7 * gap).map(halos(border = 16, _))
    info(seen.mkString(" "))
    assert(seen.flatten.min > 20)
    for ((before, after) <- seen.zip(seen.drop(1)); display <- 0 until 2) assert(Math.abs(before(display) - after(display)) < 30)
  }

  cardTest("a program that follows the light shows a grey wall as 0.18 on all its displays, whatever the exposure was before") { card =>
    val expected = 255 * SrgbCurve.fromLinear(0.18)
    for (shown <- seen(card, ArraySeq(wall)); (x, y) <- Seq((5, 5), (80, 45), (155, 85)); channel <- 0 until 3)
      assert(Math.abs(shown.rgba(x, y)(channel) - expected) <= 1, s"${shown.rgba(x, y)}")
  }

  cardTest("a lamp on one display has a halo on its neighbour too; two runs are equal bit for bit") { card =>
    val lamp = Dot(Pga3dPoint(0.15, 0, 4), radius = 4, Dot.gray(3e5))
    val Seq(plain, _) = seen(card, ArraySeq(wall)): @unchecked
    val shown = seen(card, ArraySeq(wall, lamp))
    val brighter = shown.map(pixels => pixels.all.map(at => pixels.rgba(at.x, at.y)(1) - plain.rgba(80, 45)(1)).max)
    assert(brighter.forall(_ > 5), brighter)
    for ((first, second) <- shown.zip(seen(card, ArraySeq(wall, lamp)))) assert(first.all.forall(at => first.isSame(second, at.x, at.y)))
  }
}
