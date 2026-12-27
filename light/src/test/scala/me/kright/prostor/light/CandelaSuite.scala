package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.{GlslDeviceSuite, TestCameras}
import me.kright.prostor.model.{Placement, SeenArea}
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuStruct

import org.scalactic.Tolerance

import scala.collection.immutable.ArraySeq
import scala.util.Random

final case class LampQuestion(lamp: LampRow, direction: Pga3dVector, width: Float) derives GpuStruct

/** the light by direction as shaders find it */
class CandelaSuite extends GlslDeviceSuite, Tolerance {
  private val poses = ArraySeq.tabulate(20)(i => TestCameras.pose(new Random(i), limit = 1000))

  /** candela by the piece for unit vectors in the axes of the lamp, each in a pose of its own */
  private def asked(beam: Beam, directions: ArraySeq[Pga3dVector], width: Double = 0)(using VulkanDevice): ArraySeq[Double] = lightOf(Lamp(beam), directions, width).map(_.y)

  /** the same in red, green and blue */
  private def lightOf(lamp: Lamp, directions: ArraySeq[Pga3dVector], width: Double = 0)(using VulkanDevice): ArraySeq[Pga3dVector] = withScope { scope =>
    val pictures = scope(new BeamPictures)
    val questions = directions.zipWithIndex.map { (direction, i) =>
      val pose = poses(i % poses.size)
      LampQuestion(LampRow.of(lamp, pictures(lamp.beam), Placement(pose), SeenArea.none), pose.sandwich(direction), width.toFloat)
    }
    answers(questions, "vec4(candela(from.lamp, from.direction, from.width), 0.0)", LightGlsl.candela).map(found => Pga3dVector(found.x, found.y, found.z))
  }

  private def directions(count: Int, outer: Double = Math.PI): ArraySeq[Pga3dVector] = {
    val random = new Random(7)
    ArraySeq.fill(count) {
      val z = random.between(Math.cos(outer), 1.0)
      val turn = random.between(0, 2 * Math.PI)
      Pga3dVector(Math.sqrt(1 - z * z) * Math.cos(turn), Math.sqrt(1 - z * z) * Math.sin(turn), z)
    }
  }

  deviceTest("a point shines alike all around, a cone all of it within `inner`, nothing past `outer`, evenly between them") {
    assert(asked(Beam.point(70), directions(500)).forall(found => Math.abs(found - 70) < 0.01))

    val ways = directions(2000)
    for (((inner, outer), i) <- Seq((0.3, 0.8), (1.1, 1.3), (1.0, 2.5), (0.0, Math.PI), (0.01, 0.02)).zipWithIndex) {
      for ((way, found) <- ways.zip(asked(Beam.cone(500, inner, outer), ways))) {
        val share = Math.clamp((way.z - Math.cos(outer)) / (Math.cos(inner) - Math.cos(outer)), 0, 1)
        val tolerance = if (i == 4) 250 else 0.5
        assert(Math.abs(found - 500 * share * share * (3 - 2 * share)) < tolerance, s"cone $inner to $outer, $way")
      }
    }
  }

  deviceTest("a colour is of the lamp and a factor dims it") {
    withScope { _ =>
      val red = Lamp(Beam.point(100), LampColor.like(1, 0.1, 0))
      val question = LampQuestion(LampRow.of(red, BeamPictures.none, Placement.id, SeenArea.none, factor = 0.5), Pga3dVector(0, 0, 1), 0)
      val found = answers(ArraySeq(question), "vec4(candela(from.lamp, from.direction, from.width), 0.0)", LightGlsl.candela).head
      assert(found.x / found.y === 10f +- 0.01f && found.z == 0)
      assert(0.2126 * found.x + 0.7152 * found.y === 50.0 +- 0.01)
    }
  }

  deviceTest("a picture ahead is as its function: left is +x, up is +y, dark outside and behind") {
    def headlamp(way: Pga3dVector): Double = {
      val (x, y) = (way.x / way.z, way.y / way.z)
      1000 * Math.exp(-8 * (x - 0.3) * (x - 0.3) - 60 * (y + 0.05) * (y + 0.05))
    }

    val (width, height) = (1.4, 0.5)
    val ways = directions(4000)
    for ((way, found) <- ways.zip(asked(Beam.picture(headlamp, width, height), ways))) {
      val isInside = way.z > 0 && Math.abs(way.x / way.z) < 0.99 * Math.tan(width / 2) && Math.abs(way.y / way.z) < 0.98 * Math.tan(height / 2)
      val isOutside = way.z <= 0 || Math.abs(way.x / way.z) > 1.01 * Math.tan(width / 2) || Math.abs(way.y / way.z) > 1.02 * Math.tan(height / 2)
      if (isInside) assert(Math.abs(found - headlamp(way)) < 5, s"$way")
      if (isOutside) assert(found == 0, s"$way")
    }
  }

  deviceTest("a window off the axis is as its function too, for one all below it") {
    def slope(way: Pga3dVector): Double = 500 + 300 * way.x / way.z - 700 * way.y / way.z

    val ways = directions(4000, outer = 1)
    for ((left, right, bottom, top) <- Seq((0.6, 0.3, 0.3, 0.05), (0.2, 0.5, 0.4, -0.1), (-0.3, 0.7, 0.2, 0.2))) {
      val beam = Beam.window(slope, left, right, bottom, top)
      for ((way, found) <- ways.zip(asked(beam, ways))) {
        val (x, y) = (way.x / way.z, way.y / way.z)
        // metres of a wall a metre ahead, from the nearest side of the window
        val within = Seq(Math.tan(left) - x, x + Math.tan(right), y + Math.tan(bottom), Math.tan(top) - y).min
        if (within > 0.01) assert(Math.abs(found - slope(way)) < 3 && Math.abs(beam.towards(way.x, way.y, way.z) - slope(way)) < 3, s"$way")
        if (within < -0.01) assert(found == 0 && beam.towards(way.x, way.y, way.z) == 0, s"$way")
      }
    }
  }

  deviceTest("who takes up a wide angle gets the mean of a picture") {
    def stripes(way: Pga3dVector): Double = if (Math.floor(way.x / way.z * 128 / Math.tan(0.5)).toInt % 2 == 0) 100 else 0

    val ahead = directions(200, outer = 0.2)
    val beam = Beam.picture(stripes, width = 1, height = 1)
    assert(asked(beam, ahead).exists(_ > 95) && asked(beam, ahead).exists(_ < 5))
    assert(asked(beam, ahead, width = 0.05).forall(found => Math.abs(found - 50) < 1))
  }

  deviceTest("a picture all around is as its function, exact on the axis, without a step where the octahedron is folded") {
    def lantern(way: Pga3dVector): Double = 300 + 200 * way.z + 90 * way.x * way.y - 40 * way.y

    val ways = directions(4000) :+ Pga3dVector(0, 0, 1) :+ Pga3dVector(0, 0, -1)
    val found = asked(Beam.around(lantern), ways)
    for ((way, candela) <- ways.zip(found)) assert(Math.abs(candela - lantern(way)) < 1.5, s"$way")
    assert(found(4000) === 500.0 +- 0.3)

    val step = 1e-4
    val folds = ArraySeq.tabulate(400) { i =>
      val turn = i / 2 * 2 * Math.PI / 200
      val side = if (i % 2 == 0) step else -step
      // both sides of the half planes x = 0 and y = 0 behind
      if (i < 200) Pga3dVector(side, Math.sin(turn), -Math.abs(Math.cos(turn)) - 0.01).normalizedByNorm
      else Pga3dVector(Math.sin(turn), side, -Math.abs(Math.cos(turn)) - 0.01).normalizedByNorm
    }
    asked(Beam.around(lantern), folds).grouped(2).foreach(pair => assert(Math.abs(pair(0) - pair(1)) < 0.3))
  }

  deviceTest("a picture has a colour in each direction, ahead and all around, and that of the lamp is a factor over it") {
    def candela(way: Pga3dVector): Double = 300 + 100 * way.y
    def color(way: Pga3dVector): LampColor = LampColor.like(1 + 0.5 * way.x, 1 - 0.3 * way.x, 1 + 0.5 * way.y)

    val tint = LampColor.like(1, 0.8, 0.5)
    val ahead = directions(1500, outer = 0.45)
    for ((beam, ways) <- Seq((Beam.picture(candela, 1, 1, color = color), ahead), (Beam.around(candela, side = 129, color = color), directions(1500)))) {
      val plain = asked(beam, ways)
      for (((way, found), i) <- ways.zip(lightOf(Lamp(beam, tint), ways)).zipWithIndex) {
        val expected = color(way)
        assert(Math.abs(found.x - candela(way) * expected.r * tint.r) < 2.5 && Math.abs(found.y - candela(way) * expected.g * tint.g) < 2.5 && Math.abs(found.z - candela(way) * expected.b * tint.b) < 2.5, s"$way")
        assert(Math.abs(beam.towards(way.x, way.y, way.z) - candela(way)) < 2)
        assert(plain(i) === found.y / tint.g +- 1e-2)
      }
    }
    val stripes = Beam.picture(_ => 100, 1, 1, color = way => if (Math.floor(way.x / way.z * 128 / Math.tan(0.5)).toInt % 2 == 0) LampColor.like(1, 0, 0) else LampColor.like(0, 0, 1))
    val mean = lightOf(Lamp(stripes), directions(100, outer = 0.2), width = 0.05)
    assert(mean.forall(found => Math.abs(found.x - 50 / 0.2126) < 4 && found.y == 0 && Math.abs(found.z - 50 / 0.0722) < 12))
  }

  deviceTest("a picture of one number is grey") {
    val found = lightOf(Lamp(Beam.picture(_ => 100, 1, 1)), directions(100, outer = 0.4))
    assert(found.forall(light => light.x == light.y && light.y == light.z && Math.abs(light.y - 100) < 0.1))
  }

  deviceTest("what shaders read of a beam is dark past its `outer`, to the half of a texel that shines over the edge") {
    val beams = ArraySeq(Beam.cone(100, 0.3, 0.7), Beam.picture(_ => 100, 0.8, 0.8, columns = 2), Beam.around(way => if (way.z > 0.9) 100 else 0, side = 17))
    for ((beam, i) <- beams.zipWithIndex) {
      def around(angle: Double): ArraySeq[Pga3dVector] = ArraySeq.tabulate(360) { i =>
        Pga3dVector(Math.sin(angle) * Math.cos(Math.toRadians(i)), Math.sin(angle) * Math.sin(Math.toRadians(i)), Math.cos(angle))
      }

      assert(asked(beam, around(beam.outer + 0.001)).forall(_ == 0), s"beam $i")
      assert(asked(beam, around(0.8 * beam.outer - 0.1)).exists(_ > 1), s"beam $i")
    }
  }

  deviceTest("the CPU finds the same candela by direction as shaders do") {
    def uneven(way: Pga3dVector): Double = 300 + 200 * way.z + 250 * way.x * way.y - 40 * way.y + (if (way.x > 0.2) 100 else 0)

    val ways = directions(4000) ++ directions(2000, outer = 0.6)
    val beams = ArraySeq(Beam.point(70), Beam.cone(500, 0.3, 0.8), Beam.cone(500, 1, 2.5), Beam.picture(uneven, 1, 0.5, columns = 32), Beam.around(uneven, side = 17))
    for ((beam, i) <- beams.zipWithIndex; (way, found) <- ways.zip(asked(beam, ways))) {
      assert(Math.abs(beam.towards(way.x, way.y, way.z) - found) < 0.02 * beam.candela, s"beam $i, $way")
    }
  }

  deviceTest("a beam has one picture on the device, however many lamps have it") {
    withScope { scope =>
      val pictures = scope(new BeamPictures)
      val (low, high) = (Beam.picture(_ => 1, 1, 1, columns = 16), Beam.picture(_ => 2, 1, 1, columns = 16))
      assert(pictures(low) == pictures(low) && pictures(low) != pictures(high))
      assert(pictures(Beam.point(5)) == BeamPictures.none)
      device.queue.flush()
    }
  }
}
