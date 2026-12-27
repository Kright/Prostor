package me.kright.prostor.tone

import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.VulkanFormat
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class MonitorChartSuite extends GlslDeviceSuite {
  private val (width, height) = (480, 270)
  private val pixelAngle = 0.6 / width / 0.7

  /** three monitors with frames between them, the sides turned, in one picture */
  private val viewpoint = {
    val turn = 0.8
    val screens = for (side <- ArraySeq(-1, 0, 1)) yield {
      val right = Pga3dVector(-Math.cos(turn * side), 0, -Math.sin(turn * side))
      val edge = Pga3dPoint(-0.32 * side, 0, 0.7)
      Pga3dRectangle(edge + right * (0.32 * side), halfRight = right * 0.3, halfUp = Pga3dVector(0, 0.3 * height / width, 0))
    }
    val eye = Pga3dPoint(0, 0.1, 0)
    Viewpoint(eye, ArraySeq.tabulate(3)(i => ViewGroup(Camera.through(screens(i), eye), i * width, 0, width, height)))
  }

  /** the row of rings goes through the mean way to the middles of the monitors, which is below the horizon of a high eye */
  private val tilt = {
    val toMiddles = viewpoint.groups.map(_.cameras(0).towards(0.5, 0.5).normalizedByNorm).reduce(_ + _)
    Math.atan2(toMiddles.y, toMiddles.z)
  }

  /** radians from the nearest line or ring */
  private def fromNearest(ray: Pga3dVector): Double = {
    def fromPlane(normal: Pga3dVector): Double = Math.abs(Math.asin(ray antiDotI normal.normalizedByNorm))
    val level = for (i <- -2 to 2; height = Math.toRadians(6.0 * i)) yield fromPlane(Pga3dVector(0, Math.cos(height), -Math.sin(height)))
    val ofRings = for (i <- -18 to 18; turn = Math.toRadians(10.0 * i); middle = Pga3dVector(-Math.sin(turn), 0, Math.cos(turn)); right = Pga3dVector(-Math.cos(turn), 0, -Math.sin(turn));
                       far <- Math.abs(Math.acos(Math.clamp(ray antiDotI middle, -1.0, 1.0)) - Math.toRadians(8)) +:
                         (if (i % 2 == 0) Seq(fromPlane(right + Pga3dVector(0, 1, 0)), fromPlane(right - Pga3dVector(0, 1, 0))) else Seq())) yield far
    (level ++ ofRings).min
  }

  deviceTest("rings and lines lie where the eye would see them, on all monitors alike") {
    withScope { scope =>
      val picture = scope(new HdrPicture("test", 3 * width, height, samples = 1))
      val shown = PaintedPictures.shownOf(scope, picture, VulkanFormat.Rgba32Float)
      val chart = scope(new MonitorChart(glsl))
      device.queue.run("test/chart") { list =>
        chart.prepare(list, viewpoint, picture)
        chart.draw(list, picture, shown)
      }
      val texels = PaintedPictures.floatsOf(shown.whole)
      val random = new Random(1)
      for ((group, i) <- viewpoint.groups.zipWithIndex) {
        val places = ArraySeq.fill(20_000)((random.nextInt(width), random.nextInt(height))).map { (x, y) =>
          val inPose = group.cameras(0).towards((x + 0.5) / width, (y + 0.5) / height).normalizedByNorm
          val ray = Pga3dVector(inPose.x, inPose.y * Math.cos(tilt) - inPose.z * Math.sin(tilt), inPose.y * Math.sin(tilt) + inPose.z * Math.cos(tilt))
          (far = fromNearest(ray) / pixelAngle, light = (0 until 3).map(channel => texels((y * 3 * width + i * width + x) * 4 + channel)).max)
        }
        val (on, off) = (places.filter(_.far < 0.4), places.filter(_.far > 4))
        val dark = off.map(_.light).max
        assert(on.size > 300 && off.size > 5000 && on.map(_.light).min > 2 * dark && off.map(_.light).min == dark, s"monitor $i")
      }
    }
  }
}
