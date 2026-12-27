package me.kright.prostor.light

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.{Material, Model}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.VulkanAllocationTests
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class SunMapsAllocationSuite extends SceneSuite, VulkanAllocationTests {
  deviceTest("to find and cull what is to be drawn allocates nothing, on a walk past a thing that moves") {
    withScope { scope =>
      val scene = scope(new Scene(glsl, new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.7)))), me.kright.prostor.view.HdrPicture.formats(), new OneVersion(0), room = small))
      scene.prepare(ShadowImage.formats)
      val culler = scope(new ShadowCuller(glsl))
      val boxes = scope(new PreciseBoxes)
      val maps = scope(new SunMaps(scene, SunShadows(side = 512, levels = 5), boxes))
      val model = scene.load(Model(TestShapes.sphere(rings = 8), Material("ball")))
      scene.add(model, ahead(5))
      val mover = scene.add(model, ahead(8))
      val box = Pga3dAABB(Pga3dPoint(-1, -1, -1), Pga3dPoint(1, 1, 1))
      val poses = ArraySeq.tabulate(256)(i => Pga3dTranslator.addVector(Pga3dVector(0.01 * i, 0, 8)).toMotor)
      val viewpoints = ArraySeq.tabulate(256)(i => looking(Pga3dPoint(0.05 * i, 0, 0), 64, 40))
      requireQuiet { frame =>
        val i = Math.abs(frame % 510 - 255)
        scene.move(mover, poses(i))
        boxes.ask(mover, box)
        device.queue.run("test/frame") { list =>
          val seen = scene.select(list, viewpoints(i))
          val draws = culler.begin(list, seen)
          maps.plan(list, seen, draws)
          culler.cull(list, draws)
          boxes.sun.write(list, seen)
        }.await()
      }
    }
  }
}
