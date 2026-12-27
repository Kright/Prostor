package me.kright.prostor.tone

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.tone.PaintedPictures.{floatsOf, paint, shownOf}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** An eye that gets used to the colour of light, by painted pictures: 1 is the white of the screen. */
class EyeColorSuite extends VulkanGlslSuite {
  private val width = 160
  private val height = 100
  private val camera = Camera(Pga3dMotor.id, fovY = 0.8, aspect = 1.6)
  private val oneDisplay = Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, 0, 0, width, height)))

  private val lowSun = Seq(0.45, 0.2, 0.05)
  private val lights = ArraySeq(lowSun, Seq(0.33, 0.29, 0.24), Seq(0.15, 0.2, 0.42), Seq(0.4, 0.22, 0.06))
  private val leaf = Seq(0.06, 0.12, 0.025)
  private val redPaint = Seq(0.4, 0.03, 0.02)

  private def lit(paint: Seq[Double], light: Seq[Double]): Seq[Double] = paint.zip(light).map(_ * _)
  private def colorOf(light: Seq[Double]): LightColor = LightColor.of(Illuminance(light(0), light(1), light(2))).nn
  private def isNear(a: LightColor, b: LightColor, off: Double): Boolean = Math.abs(a.longs - b.longs) < off && Math.abs(a.shorts - b.shorts) < 4 * off

  /** a picture whose upper `sky` rows have nothing in them, at a noon */
  private def pictureOf(scope: CloseableScope, viewpoint: Viewpoint = oneDisplay, sky: Int = 0)(color: (Int, Int) => Seq[Double])(using VulkanDevice): HdrPicture = {
    val size = (viewpoint.groups.map(group => group.x + group.width).max, viewpoint.groups.map(_.height).max)
    val picture = scope(new HdrPicture("test", size(0), size(1), samples = 1))
    picture.exposure = 1e-4
    paint(picture)(color)
    val things = new VulkanRenderPass("test/things", ArraySeq.empty, VulkanAttachment(picture.depth.whole, VulkanLoad.ClearDepth(0.5f)))
    device.queue.run("test/depth") { list =>
      list.render(picture.depthOnly)(_ => ())
      if (sky < size(1)) list.render(things, 0, sky, size(0), size(1) - sky)(_ => ())
    }
    picture
  }

  private def readBy(meter: Meter, picture: HdrPicture, viewpoint: Viewpoint = oneDisplay)(using VulkanDevice): LightColor | Null = {
    device.queue.run("test/meter")(meter.measure(_, viewpoint, picture)).await()
    meter.poll()
    meter.color
  }

  private def colorMeter(scope: CloseableScope)(using VulkanDevice): Meter = {
    val meter = scope(new Meter(glsl, inFlight = 1))
    meter.readsColor = true
    meter
  }

  /** the light of the pixel in the middle, 1 for white paper */
  private def shownInTheMiddle(scope: CloseableScope, picture: HdrPicture, white: LightColor, screen: Screen = Screen.neutral)(using VulkanDevice): Seq[Double] = {
    val tone = scope(new EyeTone(glsl))
    tone.white = white
    val into = shownOf(scope, picture, VulkanFormat.Rgba32Float)
    device.queue.run("test/tone")(tone.draw(_, picture, into, screen))
    val texels = floatsOf(into.whole)
    val first = (height / 2 * picture.width + picture.width / 2) * 4
    val sent = Seq.tabulate(3)(i => texels(first + i).toDouble)
    if (screen.signal == VulkanSignal.ScRgb) sent.map(_ * 80 / screen.white) else sent.map(SrgbCurve.toLinear)
  }

  deviceTest("a white card in light of several colours comes to white by the share and stays as bright, on sRGB and on HDR") {
    withScope { scope =>
      for (light <- lights; screen <- Seq(Screen.neutral, Screen(VulkanSignal.ScRgb, peak = 1000))) {
        val picture = pictureOf(scope)((_, _) => light)
        val read = readBy(colorMeter(scope), picture)
        val whole = colorOf(light)
        assert(read != null && isNear(read, whole, off = 0.005), s"$light")

        for (share <- Seq(0.0, 0.5, 1.0)) {
          val eye = new EyeAdaptation
          eye.colorShare = share
          val seen = shownInTheMiddle(scope, picture, eye.followColor(read, seconds = 0.01), screen)
          assert(isNear(colorOf(seen), new LightColor((1 - share) * whole.longs, (1 - share) * whole.shorts), off = 0.012), s"$light, $share: $seen")
          assert(Math.abs(ReferenceEyeTone.luminance(seen) / ReferenceEyeTone.luminance(light) - 1) < 0.01)
        }
      }
    }
  }

  deviceTest("a wood and a red car before the eye are not coloured light: what is grey among them tells it, the sky does not") {
    withScope { scope =>
      val noon = Seq(1.05, 0.98, 0.9)
      val blueSky = Seq(0.1, 0.17, 0.34)
      val meter = colorMeter(scope)
      for (paint <- Seq(leaf, redPaint)) {
        val picture = pictureOf(scope, sky = 40)((x, y) => if (y < 40) blueSky else lit(if (x % 10 < 2) Seq(0.3, 0.3, 0.3) else paint, noon))
        assert(isNear(readBy(meter, picture).nn, colorOf(noon), off = 0.02))
      }
    }
  }

  deviceTest("where nothing tells the colour of light, before the sky, a leaf or the dark, there is none at first and later it stays what it was") {
    withScope { scope =>
      val meter = colorMeter(scope)
      val nothing = Seq(pictureOf(scope, sky = height)((_, _) => lowSun), pictureOf(scope)((_, _) => leaf), pictureOf(scope)((_, _) => Seq(0, 0, 0)), pictureOf(scope)((_, _) => Seq.fill(3)(Double.NaN)))
      for (picture <- nothing) assert(readBy(meter, picture) == null)
      assert(isNear(readBy(meter, pictureOf(scope)((_, _) => lowSun)).nn, colorOf(lowSun), off = 0.005))
      for (picture <- nothing) assert(isNear(readBy(meter, picture).nn, colorOf(lowSun), off = 0.005))
    }
  }

  deviceTest("the colour is not read unless it is asked for, and the brightness is the same bit for bit") {
    withScope { scope =>
      val meter = scope(new Meter(glsl, inFlight = 1))
      val picture = pictureOf(scope)((x, _) => if (x < 50) lowSun else leaf)
      assert(readBy(meter, picture) == null)
      val nits = meter.poll()
      meter.readsColor = true
      assert(readBy(meter, picture) != null && meter.poll() == nits)
    }
  }

  displaysTest("three displays are one view: the one ahead counts more, and even light is read as it is") {
    withScope { scope =>
      val cockpit = TestCameras.cockpit(Pga3dMotor.id, 120, 80)
      val meter = colorMeter(scope)
      def lowSunOn(display: Int): Double = readBy(meter, pictureOf(scope, cockpit)((x, _) => if (x / 120 == display) lowSun else Seq(0.3, 0.3, 0.3)), cockpit).nn.shorts

      assert(isNear(readBy(meter, pictureOf(scope, cockpit)((_, _) => lowSun), cockpit).nn, colorOf(lowSun), off = 0.005))
      assert(lowSunOn(1) < 1.5 * lowSunOn(0) && lowSunOn(1) < 1.5 * lowSunOn(2) && lowSunOn(0) < 0)
    }
  }

  deviceTest("a night gets no colours by it: under moonlight an eye that is used to a lamp sees what it saw, by day it does not") {
    withScope { scope =>
      def moved(nitsOfWhite: Double): Double = {
        val picture = pictureOf(scope)((_, _) => Seq(0.3, 0.3, 0.3))
        picture.exposure = 1 / nitsOfWhite
        val (plain, used) = (shownInTheMiddle(scope, picture, new LightColor), shownInTheMiddle(scope, picture, colorOf(lowSun)))
        plain.zip(used).map((a, b) => Math.abs(a - b)).max
      }

      assert(moved(nitsOfWhite = 0.01) < 0.02 && moved(nitsOfWhite = 1e-4) < 3e-4 && moved(nitsOfWhite = 8000) > 0.3)
    }
  }
}
