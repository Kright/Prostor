package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.view.TestCameras.*
import me.kright.prostor.vulkan.struct.{GpuStruct, IVec3, Pad}

import scala.collection.immutable.ArraySeq
import scala.util.Random

final case class ViewedPlace(view: GpuView, metres: IVec3, pad0: Pad[4], inside: Pga3dVector, pad1: Pad[4]) derives GpuStruct

final case class ViewedPixel(view: GpuView, x: Float, y: Float, pad: Pad[8]) derives GpuStruct

class GpuViewSuite extends GlslDeviceSuite {
  private val width = 2560
  private val height = 1440
  private val top = 100

  /** the middle display of three, below the top of the picture, and a place within a kilometre of its eye that it shows at `x`, `y` */
  private final case class Sight(group: ViewGroup, view: GpuView, place: Pga3dPoint, x: Double, y: Double)

  private def sights(count: Int): ArraySeq[Sight] = {
    val random = new Random(11)
    ArraySeq.fill(count) {
      val seen = camera(random, limit = 1e5)
      val group = ViewGroup(seen, x = width, y = top, width, height)
      val x = random.nextDouble()
      val y = random.nextDouble()
      val view = GpuView(group, layer = 0, Viewpoint(seen.eye, ArraySeq(group)).origin, scale = 1)
      Sight(group, view, seen.eye + seen.towards(x, y) * random.between(1.0, 1000.0), x, y)
    }
  }

  test("the record takes 144 bytes") {
    assert(GpuStruct.sizeOf[GpuView] == 144)
  }

  deviceTest("a place within 1 km, seen 100 km from zero, is drawn in floats where doubles have it, to a hundredth of a pixel") {
    val all = sights(10_000)
    val inputs = all.map(s => ViewedPlace(s.view, s.place.wholeMetres, Pad(), s.place.insideMetre, Pad()))
    val found = answers(inputs, "from.view.clip * vec4(nearOrigin(from.metres, from.inside, from.view.origin), 1.0)", ViewGlsl.places)
    val errors = all.zip(found).map { (sight, clip) =>
      val expected = pictured(sight.group.cameras(0), sight.place)
      val dx = ((clip.x.toDouble / clip.w + 1) / 2 - expected.x) * width
      val dy = ((1 - clip.y.toDouble / clip.w) / 2 - expected.y) * height
      assert(Math.abs(clip.z.toDouble / clip.w / expected.z - 1) < 1e-4)
      Math.hypot(dx, dy)
    }
    info(s"the largest error is ${errors.max} of a pixel")
    assert(errors.max < 0.01)
  }

  deviceTest("from afar too, 5 km from zero, while the eye goes aside by parts of a pixel: nothing trembles") {
    val random = new Random(12)
    val (first, fovY) = (pose(random, limit = 5000), 1.0)
    for (distance <- ArraySeq(1.0, 10.0, 100.0, 1000.0)) {
      val step = Math.tan(fovY / 2) * 2 * distance / height * 0.13
      val all = ArraySeq.tabulate(2000) { i =>
        val seen = Camera(first, fovY, aspect = 16.0 / 9)
        val eye = seen.copy(eye = seen.eye + (seen.axisRight + seen.axisUp) * (i * step))
        val group = ViewGroup(eye.fromAfar(distance), x = width, y = top, width, height)
        val place = eye.eye + eye.towards(random.nextDouble(), random.nextDouble()) * distance + vector(random, distance / 2)
        Sight(group, GpuView(group, layer = 0, Viewpoint(eye.eye, ArraySeq(group)).origin, scale = 1), place, 0, 0)
      }
      val inputs = all.map(s => ViewedPlace(s.view, s.place.wholeMetres, Pad(), s.place.insideMetre, Pad()))
      val found = answers(inputs, "from.view.clip * vec4(nearOrigin(from.metres, from.inside, from.view.origin), 1.0)", ViewGlsl.places)
      val errors = all.zip(found).map { (sight, clip) =>
        val expected = pictured(sight.group.cameras(0), sight.place)
        Math.hypot(((clip.x.toDouble / clip.w + 1) / 2 - expected.x) * width, ((1 - clip.y.toDouble / clip.w) / 2 - expected.y) * height)
      }
      info(s"$distance m: the largest error is ${errors.max} of a pixel")
      assert(errors.max < 0.01)
    }
  }

  deviceTest("a pixel of the rectangle of its display looks at the place that is drawn there, to a hundredth of a pixel") {
    val all = sights(10_000)
    val inputs = all.map(s => ViewedPixel(s.view, x = (width + s.x * width).toFloat, y = (top + s.y * height).toFloat, Pad()))
    val found = answers(inputs, "vec4(rayAt(from.view, vec2(from.x, from.y)), 0.0)", ViewGlsl.views)
    val errors = all.zip(found).map { (sight, ray) =>
      val looksAt = pictured(sight.group.cameras(0), sight.group.cameras(0).eye + ray.xyz * 100)
      Math.hypot((looksAt.x - sight.x) * width, (looksAt.y - sight.y) * height)
    }
    info(s"the largest error is ${errors.max} of a pixel")
    assert(errors.max < 0.01)
  }

  test("an origin that is not in whole metres of Int is refused") {
    val group = ViewGroup(Camera(Pga3dMotor.id, 1.0, 1.0), 0, 0, 1, 1)
    for (x <- ArraySeq(0.5, 3e9, Double.NaN)) {
      val message = intercept[IllegalArgumentException](GpuView(group, layer = 0, Pga3dPoint(x, 0, 0), scale = 1)).getMessage.nn
      assert(message.contains("the origin of a frame is in whole metres"))
    }
  }
}
