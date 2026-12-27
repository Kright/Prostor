package me.kright.prostor.scene

import me.kright.gametools.matrix.*
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewMatrix4d}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{Material, MaterialState, Model}
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.VulkanTestPictures.read

import java.lang.foreign.{MemorySegment, ValueLayout}
import scala.collection.immutable.ArraySeq

/** Balls of a metre in a row along x, 4 m apart, under a light straight above: into tiles of 160 × 32 texels, 8 a metre. */
class ShadowDrawsSuite extends SceneSuite {
  private val viewpoint = looking(Pga3dPoint(-30.5, 20.25, 7), 64, 40)
  private val far = -2.0
  private val near = 8.0
  private val fromAbove = {
    Pga3dViewMatrix4d.orthographic(Pga3dAABB(Pga3dPoint(-10, -2, far - near), Pga3dPoint(10, 2, 0))) *
      Pga3dViewMatrix4d.view(Pga3dPoint(0, near, 0), forward = Pga3dVector(0, -1, 0), up = Pga3dVector(0, 0, -1))
  }

  /** @return the height of what is seen in the middle of each of the five balls, left to right; `far` where nothing is */
  private def heights(depths: Array[Int], tile: Int): Seq[Double] = for (ball <- 0 until 5) yield {
    val depth = depths((tile * 32 + 16) * 160 + 16 + 32 * ball) / 65535.0
    Math.rint((far + depth * (near - far)) * 100) / 100
  }

  deviceTest("maps of what stands, of what moves and of both, one without a group; glass and markings cast nothing, and what is over the near side does") {
    withScope { scope =>
      val scene = scope(new Scene(glsl, dark, HdrPicture.formats(), new OneVersion(0), room = small))
      val culler = scope(new ShadowCuller(glsl))
      val image = scope(new VulkanImage(VulkanImageInfo("test/map", VulkanFormat.D16, 160, 4 * 32, target = true)))
      val pass = new VulkanRenderPass("test/map", ArraySeq.empty, VulkanAttachment(image.whole, VulkanLoad.ClearDepth(0)))
      scene.prepare(ShadowImage.formats)

      def ball(name: String, state: MaterialState = MaterialState.Opaque): SceneModel = scene.load(Model(TestShapes.sphere(), Material(name, state)))
      val solid = ball("solid")
      scene.add(solid, at(-8, 0, 0))
      val moving = scene.add(solid, at(-4, 0, 0))
      scene.add(ball("glass", MaterialState.Blended), at(0, 0, 0))
      scene.add(ball("paint", MaterialState.Marking()), at(0, 1, 0))
      scene.add(ball("cut", MaterialState.CutOut(0.5)), at(4, 20, 0))
      val named = scene.add(solid, at(8, 2, 0))
      val track = scope(scene.trackCasters())
      device.queue.run("test/before") { list =>
        scene.select(list, viewpoint)
        track.take(list)
      }

      scene.move(moving, at(-4, 1, 0))
      device.queue.run("test/draw") { list =>
        val seen = scene.select(list, viewpoint)
        track.take(list)
        val draws = culler.begin(list, seen)
        val owner = new ToldMaps
        draws.add(fromAbove, ViewKind.StillShadow, owner, tag = 0)
        draws.add(fromAbove, ViewKind.MovingShadow, owner, tag = 1)
        draws.add(fromAbove, ViewKind.Shadow, owner, tag = 2)
        draws.add(fromAbove, ViewKind.Shadow, owner, tag = 3, except = scene.groupOf(named))
        culler.cull(list, draws)
        assert(draws.rowCount == 2)
        draws.declareReads(list, scene)
        list.render(pass) { render =>
          for (map <- 0 until draws.size) {
            render.within(0, 32 * map, 160, 32)
            draws.draw(render, scene, map)
          }
        }
      }
      val depths = MemorySegment.ofArray(read(image.whole)).toArray(ValueLayout.JAVA_SHORT_UNALIGNED).map(_ & 0xffff)
      assert(heights(depths, tile = 0) == Seq(1.0, far, far, near, 3.0))
      assert(heights(depths, tile = 1) == Seq(far, 2.0, far, far, far))
      assert(heights(depths, tile = 2) == Seq(1.0, 2.0, far, near, 3.0))
      assert(heights(depths, tile = 3) == Seq(1.0, 2.0, far, near, far))
    }
  }
}
