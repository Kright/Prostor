package me.kright.prostor.scene

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{Camera, ViewGroup, Viewpoint}
import me.kright.prostor.vulkan.VulkanAllocationTests

import scala.collection.immutable.ArraySeq

class LevelMirrorAllocationSuite extends SceneSuite, VulkanAllocationTests {
  deviceTest("a frame with a level mirror allocates a few kilobytes more than one without") {
    withScene(daylight, new OneVersion(0)) { scene =>
      TestMirrors.addBalls(scene, rings = 4)
      val eye = Pga3dPoint(0.3, 1, 0)
      val camera = Camera(eye, forward = Pga3dVector(0.1, -0.25, -1), up = Pga3dVector(0.05, 1, 0), Pga3dViewWindow.symmetric(0.8, 1.6))
      val viewpoint = Viewpoint(eye, ArraySeq(ViewGroup(camera, 0, 0, 320, 200)))
      withPicture(viewpoint) { picture =>
        scene.prepare(picture.colorOverDepth.targets)
        def bytesAt(height: Double): Long = {
          scene.mirrors.level.height = height
          leastBytes() { _ =>
            device.queue.run("test/level") { list =>
              val seen = scene.select(list, viewpoint)
              scene.mirrors.draw(list, seen, picture)()
              scene.opaque(list, scene.prepass(list, seen, picture))
            }.await()
          }
        }

        val bytes = bytesAt(-1) - bytesAt(Double.NaN)
        info(s"$bytes bytes a frame")
        assert(bytes > 0 && bytes < 6000)
      }
    }
  }
}
