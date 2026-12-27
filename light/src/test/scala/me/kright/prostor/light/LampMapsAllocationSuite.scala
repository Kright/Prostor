package me.kright.prostor.light

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.{Material, Model, SeenArea}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.VulkanAllocationTests
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class LampMapsAllocationSuite extends SceneSuite, VulkanAllocationTests {
  deviceTest("a frame allocates nothing, on a drive past a hundred lamps of which one moves, as a ball in a precise box does, with a budget that is short") {
    withScope { scope =>
      val scene = scope(new Scene(glsl, TestNight.clear, me.kright.prostor.view.HdrPicture.formats(), new OneVersion(0), room = small, lighting = LampLighting))
      scene.prepare(ShadowImage.formats)
      val culler = scope(new ShadowCuller(glsl))
      val boxes = scope(new PreciseBoxes)
      val maps = scope(new LampMaps(scene, scope(new MapRowPlacer(glsl)), LampShadows(megabytes = 8, texelsAFrame = 1 << 20), boxes))
      val box = Pga3dAABB(Pga3dPoint(-1, -1, -1), Pga3dPoint(1, 1, 1))
      val model = scene.load(Model(TestShapes.sphere(rings = 8), Material("ball")))
      scene.add(model, ahead(5))
      val mover = scene.add(model, ahead(8))
      val poses = ArraySeq.tabulate(256)(i => Pga3dTranslator.addVector(Pga3dVector(0.01 * i, 0, 8)).toMotor)
      val viewpoints = ArraySeq.tabulate(256)(i => looking(Pga3dPoint(0.5 * i, 0, 0), 64, 40))
      val light = new FrameLamps
      val lamp = Lamp(Beam.point(100), LampColor.white, reach = 12)
      val volumes = ArraySeq.tabulate(256)(i => LampVolume.of(lamp, Pga3dTranslator.addVector(Pga3dVector(0.01 * i, 5, 0)).toMotor))
      for (i <- 0 until 100) light.still.put(i, lamp, Pga3dTranslator.addVector(Pga3dVector(3 * i, 5, 8)).toMotor)
      val row = LampRow.of(lamp, BeamPictures.none, me.kright.prostor.model.Placement.id, SeenArea.none)
      requireQuiet { frame =>
        val i = Math.abs(frame % 510 - 255)
        scene.move(mover, poses(i))
        light.moving.put(100, volumes(i))
        boxes.ask(mover, box)
        device.queue.run("test/frame") { list =>
          val seen = scene.select(list, viewpoints(i))
          val draws = culler.begin(list, seen)
          maps.plan(list, seen, light, draws)
          culler.cull(list, draws)
          maps.draw(list)
          maps.write(list, seen)
          light.write(list, viewpoints(i), count = 101, maps = maps)(_ => row)
        }.await()
      }
    }
  }
}
