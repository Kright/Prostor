package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.view.{TestCameras, Viewpoint}
import me.kright.prostor.model.{Material, Model, Placement, SolidMesh}
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.{VulkanAllocationTests, VulkanDevice}

import scala.collection.immutable.ArraySeq

class BentMeshAllocationSuite extends SceneSuite, VulkanAllocationTests {
  deviceTest("a frame in which five models bend by 40 bones allocates nothing once warm") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val rod = SolidMesh.sphere("rod", radius = 1).onBones(3, 39)(point => point.x)
      val models = ArraySeq.fill(5)(scene.load(Model(rod, Material("steel"))))
      for ((model, i) <- models.zipWithIndex) scene.add(model, at(i, 0, 5))
      val viewpoint = TestCameras.cockpit(Pga3dMotor.id, width = 64, height = 40)
      val places = FlatArray.from(Array.tabulate(1000)(i => Placement.at(0.01 * i, 0, 0, yaw = 0.01 * i)))
      val bones = FlatArray.from(ArraySeq.fill(40)(Placement.id))
      requireQuiet(frame(scene, models, places, bones, viewpoint, _))
    }
  }

  private def frame(scene: Scene, models: ArraySeq[SceneModel], places: FlatArray[Placement], bones: FlatArray[Placement], viewpoint: Viewpoint, i: Int)
                   (using VulkanDevice): Unit = {
    var k = 0
    while (k < models.length) {
      // by numbers: a copy by an object is one
      System.arraycopy(places.array, (i + k) % places.size * 9, bones.array, 39 * 9, 9)
      scene.bend(models(k), bones)
      k += 1
    }
    device.queue.run("test/frame")(scene.select(_, viewpoint)).await()
  }
}
