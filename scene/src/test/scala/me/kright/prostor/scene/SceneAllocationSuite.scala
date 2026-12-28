package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.view.TestCameras
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.VulkanAllocationTests

import scala.collection.immutable.ArraySeq
import scala.util.Random

class SceneAllocationSuite extends SceneSuite, VulkanAllocationTests {
  for (count <- ArraySeq(10, 20_000); skips <- ArraySeq(false, true)) {
    deviceTest(s"a frame of $count objects on three displays with twenty panes of glass and twenty of a colour behind them, in which a car, a colour and a lamp change, allocates a few kilobytes for a display${if (skips) ", without what is covered too" else ""}") {
      withScene(daylight, new OneVersion(0), TestTypes.tinted) { scene =>
        scene.skipsCovered = skips
        val random = new Random(1)
        val painted = Material("painted", slot = TestTypes.tintedSlot(0.2, 0.9, 0.4, TestShapes.plain("tint", 255, 255, 255)))
        val lamp = Node("lamp", TestScenes.at(0, 1, 0), ArraySeq(MeshPart(TestShapes.sphere(rings = 4), Material("glass", emission = LinearColor(9, 9, 9)))), ArraySeq.empty)
        val model = scene.load(new Model(Node("car", Placement.id, ArraySeq(MeshPart(TestShapes.sphere(rings = 6), painted)), ArraySeq(lamp)), ArraySeq.empty))
        val car = scene.add(model, TestScenes.at(0, 0, 6))
        val behind = ArraySeq.fill(count)(TestScenes.at(random.between(-200.0, 200.0), 0, random.between(-500.0, -100.0)))
        scene.add(model, FlatArray.from(behind))
        val panes = scene.load(Model(TestShapes.wall(1), Material("pane", transmission = 1)))
        val tinted = scene.load(Model(TestShapes.wall(1), Material("tinted", transmission = 1, baseColor = LinearColor(0.9, 0.5, 0.1))))
        for ((glass, nearest) <- ArraySeq(panes -> 4.0, tinted -> 12.0)) scene.add(glass, FlatArray.from(ArraySeq.fill(20)(TestScenes.at(random.between(-3.0, 3.0), 0, random.between(nearest, nearest + 5)))))
        val poses = ArraySeq.tabulate(100)(i => TestCameras.pose(random, 5))
        val paints = model.materials.filter(_.value.name == "painted")
        val colors = ArraySeq(painted, painted.copy(roughness = 0.3))
        val viewpoint = TestCameras.cockpit(Pga3dMotor.id, width = 64, height = 40)
        withPicture(viewpoint) { picture =>
          // the planes of the displays and what has changed
          requireAtMost(bytes = 2600 * viewpoint.groups.size) { i =>
            scene.move(car, poses(i % poses.size))
            scene.emit(car, 1.0 / (1 + i % 5))
            scene.change(paints(0), colors(i % 2))
            device.queue.run("test/frame")(draw(_, scene, viewpoint, picture)).await()
          }
        }
      }
    }
  }
}
