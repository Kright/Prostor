package me.kright.prostor.scene

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewMatrix4d}
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.{HdrPicture, Viewpoint}
import me.kright.prostor.scene.TestScenes.{cockpit, models}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.util.Random

class ShadowCullerAllocationSuite extends SceneSuite, VulkanAllocationTests {
  private val maps = 10
  /** far from all things: what the CPU does is the same, and llvmpipe draws nothing thousands of times */
  private val clip = Pga3dViewMatrix4d.orthographic(Pga3dAABB(Pga3dPoint(9000, -50, -50), Pga3dPoint(9100, 50, 50)))

  private def withThings(body: (Scene, ShadowCuller, ShadowImage, Viewpoint) => Unit)(using VulkanDevice): Unit = withScope { scope =>
    val random = new Random(1)
    val scene = scope(new Scene(glsl, dark, HdrPicture.formats(), new OneVersion(0), room = small, compiling = ShaderCompiling.Beforehand))
    scene.prepare(ShadowImage.formats)
    for (model <- models(random, scene.tables)) scene.add(model, TestParts.placements(random, 5))
    body(scene, scope(new ShadowCuller(glsl)), scope(new ShadowImage("test/map", side = 64)), cockpit(random, Pga3dPoint(0, 0, 0), displays = 1))
  }

  private def cull(list: VulkanCommandList, scene: Scene, culler: ShadowCuller, viewpoint: Viewpoint, owner: ExpectingOwner): ShadowDraws = {
    val draws = culler.begin(list, scene.select(list, viewpoint))
    for (tag <- FastRange(maps)) draws.add(clip, ViewKind.Shadow, owner, tag, owner.expected)
    culler.cull(list, draws)
    draws
  }

  deviceTest("a frame that culls ten maps and tells their owners allocates nothing once warm") {
    withThings { (scene, culler, _, viewpoint) =>
      val owner = new ExpectingOwner
      requireQuiet(_ => device.queue.run("test/frame")(cull(_, scene, culler, viewpoint, owner)).await())
    }
  }

  deviceTest("a frame that draws them too allocates nothing once warm") {
    withThings { (scene, culler, image, viewpoint) =>
      val owner = new ExpectingOwner
      requireQuiet { _ =>
        device.queue.run("test/frame") { list =>
          val draws = cull(list, scene, culler, viewpoint, owner)
          draws.declareReads(list, scene)
          list.render(image.cleared)(render => for (map <- FastRange(maps)) draws.draw(render, scene, map))
        }.await()
      }
    }
  }
}
