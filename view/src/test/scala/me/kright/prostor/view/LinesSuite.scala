package me.kright.prostor.view

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.geom.Pga3dMatrix4d
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.vulkan.{VulkanDevice, VulkanGlslSuite}
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class LinesSuite extends VulkanGlslSuite {
  private final case class Added(from: Pga3dPoint, to: Pga3dPoint, width: Double, opacity: Double)

  private val ahead = Camera(Pga3dMotor.id, fovY = 1.0, aspect = 1.0)

  /** what is left of each pixel of a black picture under white lines, by the formulas of a plane and doubles */
  private def expected(viewpoint: Viewpoint, layer: Int, lines: ArraySeq[Added], x: Int, y: Int): Double = {
    val group = viewpoint.groups.find(_.contains(x, y)).get
    lines.foldLeft(0.0) { (light, line) =>
      val alpha = line.opacity * Math.min(line.width, 1) *
        Math.clamp(Math.max(line.width, 1) / 2 + 0.5 - distanceTo(group, group.cameras(layer), viewpoint.origin, line, x + 0.5, y + 0.5), 0.0, 1.0)
      light * (1 - alpha) + alpha
    }
  }

  private def distanceTo(group: ViewGroup, camera: Camera, origin: Pga3dPoint, line: Added, x: Double, y: Double): Double = {
    val matrix = camera.toClip(origin)
    val Seq(a, b) = Seq(line.from, line.to).map(end => Pga3dMatrix4d.multiply(matrix, (end - origin).toPointUnsafe))
    if (a.w < camera.near && b.w < camera.near) return Double.PositiveInfinity
    def pixel(share: Double): (x: Double, y: Double) = {
      val w = a.w + share * (b.w - a.w)
      (x = group.x + group.width * (1 + (a.x + share * (b.x - a.x)) / w) / 2, y = group.y + group.height * (1 - (a.y + share * (b.y - a.y)) / w) / 2)
    }
    val atNear = (camera.near - a.w) / (b.w - a.w)
    val from = pixel(if (a.w < camera.near) atNear else 0)
    val to = pixel(if (b.w < camera.near) atNear else 1)
    val (dx, dy) = (to.x - from.x, to.y - from.y)
    val share = Math.clamp(((x - from.x) * dx + (y - from.y) * dy) / Math.max(dx * dx + dy * dy, 1e-9), 0.0, 1.0)
    Math.hypot(x - from.x - share * dx, y - from.y - share * dy)
  }

  private def drawn(viewpoint: Viewpoint, samples: Int, exposure: Double = 1.0 / 16)(fill: Lines => Unit)
                   (using VulkanDevice): ArraySeq[HdrTestPixels] = withScope { scope =>
    val picture = scope(new HdrPicture("test", viewpoint.groups.map(group => group.x + group.width).max, viewpoint.groups(0).height,
      layers = viewpoint.groups(0).cameras.size, samples = samples))
    picture.exposure = exposure
    val lines = scope(new Lines(glsl))
    fill(lines)
    device.queue.run("test/lines") { list =>
      list.render(picture.cleared)(_ => ())
      lines.draw(list, viewpoint, picture)
      picture.resolve(list)
    }
    ArraySeq.tabulate(picture.layers)(HdrTestPixels.of(picture, _))
  }

  for (samples <- ArraySeq(1, 4); zero <- ArraySeq(Pga3dVector(0, 0, 0), Pga3dVector(1e6 + 0.4, 55.3, -3e6))) {
    displaysTest(s"lines before, behind and through the eye have their width in pixels and round ends, however long, on three displays and in two eyes, $samples samples a pixel, at $zero") {
      val random = new Random(7)
      val pose = Pga3dTranslator.addVector(zero).geometric(TestCameras.rotor(random))
      for (viewpoint <- ArraySeq(TestCameras.cockpit(pose, width = 160, height = 100), TestCameras.headset(160, 100))) {
        val near = viewpoint.position
        val camera = viewpoint.groups(0).cameras(0)
        val inSight = camera.eye + camera.towards(0.5, 0.5)
        val farAside = inSight + (camera.towards(1, 0.5) - camera.towards(0, 0.5)) * 5000 - camera.towards(0.5, 0.5) * 1.5
        val lines = Added(farAside, inSight, width = 3, opacity = 1) +: ArraySeq.fill(80) {
          val from = near + TestCameras.vector(random, limit = 6)
          val to = if (random.nextInt(8) == 0) from else from + TestCameras.vector(random, limit = Math.pow(10, random.between(-2.0, 3.0)))
          Added(from, to, width = random.between(0.2, 6.0), opacity = random.nextInt(256) / 255.0)
        }
        val seen = drawn(viewpoint, samples)(all => lines.foreach(line => all.add(line.from, line.to, LineColor.white.withOpacity(line.opacity), line.width)))
        for ((pixels, layer) <- seen.zipWithIndex) {
          val errors = pixels.all.map((x, y) => Math.abs(pixels.texel(x, y, 0) / HdrPicture.white - expected(viewpoint, layer, lines, x, y)))
          assert(errors.max < 0.03 && errors.sum / errors.size < 1e-3, s"${errors.max}")
          assert(pixels.all.count((x, y) => pixels.texel(x, y, 0) > 0) > 1000)
        }
      }
    }
  }

  deviceTest("a colour is that of the screen at any exposure, and a later line lies over an earlier one") {
    val picture = Viewpoint(Pga3dPoint(0, 0, 0), ArraySeq(ViewGroup(ahead, x = 0, y = 0, 32, 32)))
    for (exposure <- ArraySeq(1e-5, 1.0)) {
      val seen = drawn(picture, samples = 4, exposure) { lines =>
        lines.add(Pga3dPoint(-1, 0, 5), Pga3dPoint(1, 0, 5), LineColor.white, width = 8)
        lines.add(Pga3dPoint(-1, 0, 9), Pga3dPoint(1, 0, 9), LineColor(1, 0.5, 0), width = 4)
      }(0)
      val stored = ArraySeq.tabulate(3)(channel => SrgbCurve.fromLinear(seen.texel(16, 16, channel) / HdrPicture.white))
      assert(stored.zip(ArraySeq(1.0, 0.5, 0.0)).forall((found, asked) => Math.abs(found - asked) < 0.01), stored)
    }
  }

  deviceTest("what is behind a thing is not seen, or as `hidden` says; what lies on it is whole, and a line leaves no depth") {
    withScope { scope =>
      val dots = scope(new TestDots(glsl))
      val picture = scope(new HdrPicture("test", 32, 32))
      val lines = scope(new Lines(glsl))
      val viewpoint = Viewpoint(ahead, picture)
      val wall = Dot(Pga3dPoint(0, 0, 10), radius = 100, Dot.gray(0))

      def middle(hidden: Double)(distances: Double*): Double = {
        lines.clear()
        lines.hidden = hidden
        for (distance <- distances) lines.add(Pga3dPoint(-0.1 * distance, 0, distance), Pga3dPoint(0.1 * distance, 0, distance), LineColor.white, width = 6)
        device.queue.run("test/lines") { list =>
          dots.draw(list, picture, picture.cleared, viewpoint, ArraySeq(wall))
          lines.draw(list, viewpoint, picture)
          picture.resolve(list)
        }
        HdrTestPixels.of(picture).texel(16, 16, 0) / HdrPicture.white
      }

      assert(middle(hidden = 0)(9) == 1 && middle(hidden = 0)(10) == 1 && middle(hidden = 0)(10.2) == 0)
      assert(Math.abs(middle(hidden = 0.25)(10.2) - 0.25) < 1e-3 && middle(hidden = 0.25)(9) == 1)
      assert(middle(hidden = 1)(10.2) == 1)
      assert(Math.abs(middle(hidden = 0.25)(9, 10.2) - 1) < 1e-3)
      assert(middle(hidden = 0)() == 0)
    }
  }
}
