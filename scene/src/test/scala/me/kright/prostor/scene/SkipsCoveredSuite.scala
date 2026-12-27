package me.kright.prostor.scene

import me.kright.gametools.pga3d.*
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** [[Scene.skipsCovered]]: nothing of it is seen but the time of a frame. */
class SkipsCoveredSuite extends MazeFlights {
  private def requireSame(samples: Int, eyes: Pga3dMotor => Viewpoint)(using VulkanDevice): Unit = {
    val plain = flight(samples, eyes)(_.skipsCovered = false)
    val skipping = flight(samples, eyes)(_.skipsCovered = true)
    for (i <- plain.indices; eye <- plain(i).pixels.indices) requireEqual(plain(i).pixels(eye), skipping(i).pixels(eye), s"frame $i, eye $eye")
    val (all, seen) = (plain.map(frame => countSeen(frame.seen)), skipping.map(frame => countSeen(frame.seen)))
    info(s"of ${all.mkString(" ")} objects are drawn ${seen.mkString(" ")}")
    if (canSkip(samples)) assert(all.head == seen.head && all.tail.lazyZip(seen.tail).forall((plain, skipping) => skipping < plain))
    else assert(all == seen)
  }

  for (samples <- ArraySeq(1, 4, 8)) {
    deviceTest(s"a flight through a maze is the same bit for bit, frame by frame, $samples samples a pixel") {
      requireSamples(samples)
      requireSame(samples, oneDisplay)
    }

    displaysTest(s"the same on three displays of odd sizes, $samples samples") {
      requireSamples(samples)
      requireSame(samples, TestCameras.cockpit(_, width = 333, height = 205))
    }
  }

  displaysTest("the same for two eyes of one group, as of a headset, a metre apart: each has a depth of its own") {
    assume(!isSoftware, "it dies of this scene in two layers, with nothing left out too")
    requireSame(samples = 4, twoEyes)
  }

  /** the pixels that a sphere may touch, by the angles between the axis and the lines that touch it; empty at the near plane */
  private def pixelsOf(sphere: Pga3dSphere, camera: Camera, group: ViewGroup): Option[(minX: Double, minY: Double, maxX: Double, maxY: Double)] = {
    val to = sphere.center - camera.eye
    val ahead = to.antiDotI(camera.axisForward)
    if (ahead - sphere.r <= camera.near * 1.01) None else {
      def slopes(aside: Double): (Double, Double) = {
        val (middle, half) = (Math.atan2(aside, ahead), Math.asin(sphere.r / Math.hypot(aside, ahead)))
        (Math.tan(middle - half), Math.tan(middle + half))
      }
      val window = camera.window
      val ((left, right), (bottom, top)) = (slopes(to.antiDotI(camera.axisRight)), slopes(to.antiDotI(camera.axisUp)))
      Some((minX = (left - window.left) / window.width * group.width, minY = (window.top - top) / window.height * group.height,
        maxX = (right - window.left) / window.width * group.width, maxY = (window.top - bottom) / window.height * group.height))
    }
  }

  deviceTest("what is left out is behind the depth of the picture in every pixel its sphere may touch, and what is behind it with a margin is left out") {
    withScene(daylight, lods) { scene =>
      withScope { scope =>
        val maze = new TestMaze(scene, scope)
        scene.skipsCovered = true
        val viewpoint = oneDisplay(posed(Pga3dVector(3, 0, -5), yaw = 0.4))
        val group = viewpoint.groups(0)
        val camera = group.cameras(0)
        withPicture(viewpoint, samples = 1) { picture =>
          scene.prepare(picture.colorOverDepth.targets)
          assert(slotsSeen(frameOf(scene, viewpoint, picture).seen, list = 1).nonEmpty, "of the first frame nothing is known")
          val second = frameOf(scene, viewpoint, picture).seen
          val seen = slotsSeen(second)
          assert(slotsSeen(second, list = second.listCount).isEmpty, "all that is seen was drawn in the first part")
          scene.skipsCovered = false
          val inView = slotsSeen(frameOf(scene, viewpoint, picture).seen)
          val readback = scope(new VulkanReadback("test/depth", picture.depth.whole.bytes))
          device.queue.run("test/depth")(_.read(picture.depth.whole, readback))
          val depths = readback.await().toArray(ValueLayout.JAVA_FLOAT)

          def farthest(minX: Double, minY: Double, maxX: Double, maxY: Double): Double = {
            val depthsThere = for {
              y <- Math.max(minY.floor.toInt, 0) to Math.min(maxY.floor.toInt, group.height - 1)
              x <- Math.max(minX.floor.toInt, 0) to Math.min(maxX.floor.toInt, group.width - 1)
            } yield depths(y * group.width + x).toDouble
            depthsThere.minOption.getOrElse(1.0)
          }

          val firstPaint = maze.paints.parts(0).firstSlot
          val isPaint = (firstPaint until firstPaint + maze.paints.objectCount).toSet
          assert(isPaint.intersect(inView).subsetOf(seen))
          val left = inView -- seen
          val certain = for {
            slot <- inView -- isPaint
            sphere = scene.tables.objects.sphere(slot)
            around <- pixelsOf(sphere, camera, group)
            nearest = camera.near / ((sphere.center - camera.eye).antiDotI(camera.axisForward) - sphere.r)
          } yield {
            if (left(slot)) assert(nearest < farthest(around.minX, around.minY, around.maxX, around.maxY), s"$slot is left out, $sphere")
            // four texels of the level that is read are at most twelve times as wide as the sphere
            val slack = Math.max(around.maxX - around.minX, around.maxY - around.minY) + 4
            val isFarBehind = nearest * 1.001 < farthest(around.minX - slack, around.minY - slack, around.maxX + slack, around.maxY + slack)
            if (isFarBehind) Some(slot) else None
          }
          info(s"${inView.size} in view, ${left.size} left out, ${certain.flatten.size} behind with a margin")
          assert(left.forall(slot => pixelsOf(scene.tables.objects.sphere(slot), camera, group).nonEmpty))
          assert(certain.flatten.subsetOf(left) && certain.flatten.size > 100 && seen.size > 100)
        }
      }
    }
  }

  deviceTest("counts tell what is behind other things, for the eyes of the last frame, and its triangles are not among those that are drawn") {
    withScene(daylight, lods) { scene =>
      withScope { scope =>
        new TestMaze(scene, scope)
        val viewpoint = oneDisplay(posed(Pga3dVector(3, 0, -5), yaw = 0.4))
        withPicture(viewpoint, samples = 1) { picture =>
          scene.prepare(picture.colorOverDepth.targets)

          def counted(of: Viewpoint): ViewCounts = Using.resource(scene.count(of, picture))(_.await()).displays(0)

          frameOf(scene, viewpoint, picture)
          val plain = counted(viewpoint)
          assert(plain.covered == 0 && plain.coveredTriangles == 0)
          scene.skipsCovered = true
          frameOf(scene, viewpoint, picture)
          val frame = frameOf(scene, viewpoint, picture)
          val (skipping, covered) = Using.resource(scene.count(viewpoint, picture))(counting => (counting.await().displays(0), counting.covered))
          assert(skipping.objects == countSeen(frame.seen) && skipping.objects < plain.objects && skipping.draws < plain.draws)
          assert(skipping.objects + skipping.covered == plain.objects && skipping.triangles + skipping.coveredTriangles == plain.triangles)
          val balls = scene.tables.objects.placedParts.flatMap(placed => (0 until placed.count).map(i => scene.tables.objects.sphere(placed.firstSlot + i)))
          assert(covered.size == skipping.covered && covered.forall(ball => balls.exists(other => (other.center - ball.center).norm < 1e-6 && ball.r >= other.r)))
          assert(skipping.beyond.map(_.objects) == plain.beyond.map(_.objects))
          assert(skipping.toString.contains(s"not drawn: ${CountText.of(skipping.covered, "object")} of ${CountText.of(skipping.coveredTriangles, "triangle")} behind other things"))
          assert(counted(oneDisplay(posed(Pga3dVector(3, 0, -5), yaw = 0.5))).covered == 0)
          scene.skipsCovered = false
          frameOf(scene, viewpoint, picture)
          assert(counted(viewpoint) == plain)
        }
      }
    }
  }

  deviceTest("two pictures and two places in one of them are each known by themselves, and what is kept for them goes with the setting") {
    withScene(daylight, lods) { scene =>
      withScope { scope =>
        new TestMaze(scene, scope)
        scene.skipsCovered = true
        val whole = oneDisplay(posed(Pga3dVector(3, 0, -5), yaw = 0.4))
        val camera = whole.groups(0).cameras(0)
        val panes = ArraySeq(whole, Viewpoint(whole.origin, ArraySeq(ViewGroup(camera, x = 100, y = 50, width = 300, height = 200))))

        def pyramids: Int = device.lifetimes.live.count(resource => resource.isInstanceOf[VulkanImage] && resource.label == "scene/pyramid")

        withPicture(whole, samples = 1) { picture =>
          withPicture(whole, samples = 1) { other =>
            scene.prepare(picture.colorOverDepth.targets)
            val firsts = for (into <- ArraySeq(picture, other); pane <- panes) yield countSeen(frameOf(scene, pane, into).seen)
            val nexts = for (into <- ArraySeq(picture, other); pane <- panes) yield countSeen(frameOf(scene, pane, into).seen)
            assert(firsts.lazyZip(nexts).forall(_ > _) && pyramids == 4, s"$firsts $nexts")
          }
          frameOf(scene, Viewpoint(whole.origin, ArraySeq(ViewGroup(camera, x = 0, y = 0, width = 90, height = 60))), picture)
          assert(pyramids == 3)
          scene.skipsCovered = false
          frameOf(scene, whole, picture)
          assert(pyramids == 0)
        }
      }
    }
  }
}
