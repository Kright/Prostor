package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}
import me.kright.prostor.model.{Material, Model}
import me.kright.prostor.vulkan.VulkanAllocationTests

import scala.collection.immutable.ArraySeq

class SceneMirrorsAllocationSuite extends SceneSuite, VulkanAllocationTests {
  for (isAimed <- ArraySeq(false, true)) deviceTest(s"three mirrors on three displays allocate a few kilobytes a frame each${if (isAimed) ", aimed anew in each frame too" else ""}") {
    withScene(daylight, new OneVersion(0)) { scene =>
      TestMirrors.addBalls(scene, rings = 4)
      val glass = scene.load(Model(TestShapes.wall(0.3), MirrorMaterial(Material("silver"))))
      val nodes = ArraySeq(-0.6, 0.0, 0.6).map(x => scene.add(glass, ahead(1, x)))
      val turns = ArraySeq.tabulate(10)(i => Pga3dRotor.rotation(Pga3dVector(0, 0, -1), Pga3dVector(0.01 * i, 0.02, -1).normalizedByNorm))
      val viewpoint = TestMirrors.monitors(64, 40)
      withPicture(viewpoint) { picture =>
        def bytesOf(isWithMirrors: Boolean): Long = leastBytes() { i =>
          if (isAimed) nodes.foreach(scene.mirrors.turn(_, turns(i % turns.size)))
          device.queue.run("test/mirrors") { list =>
            val seen = scene.select(list, viewpoint)
            if (isWithMirrors) scene.mirrors.draw(list, seen, picture)()
            scene.opaque(list, scene.prepass(list, seen, picture))
          }.await()
        }

        val bytes = bytesOf(isWithMirrors = true) - bytesOf(isWithMirrors = false)
        assert(scene.mirrors.views.size == 3)
        info(s"$bytes bytes a frame")
        assert(bytes < 3 * 5000)
      }
    }
  }
}
