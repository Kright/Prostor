package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.importer.{ImportSettings, ModelImport}
import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.MaterialTable
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** What stands in a scene, into a depth of one's own. */
class SceneCastersSuite extends SceneSuite {
  private val viewpoint = looking(Pga3dPoint(0, 0, 0), 320, 80)

  /** @return the depth of the picture and that of the casters */
  private def depths(scene: Scene, isPrepared: Boolean = true)(using VulkanDevice): (ArraySeq[Float], ArraySeq[Float]) = withScope { scope =>
    val picture = scope(new HdrPicture("test", 320, 80, samples = 1))
    val map = scope(new VulkanImage(VulkanImageInfo("test/map", HdrPicture.depthFormat, 320, 80, target = true)))
    val pass = new VulkanRenderPass("test/map", ArraySeq.empty, VulkanAttachment(map.whole, VulkanLoad.ClearDepth(0)))
    scene.prepare(picture.colorOverDepth.targets)
    if (isPrepared) scene.prepare(pass.targets)
    device.queue.run("test/casters") { list =>
      val seen = scene.select(list, viewpoint)
      val draws = scene.prepass(list, seen, picture)
      scene.declareCasters(list, seen)
      draws.declareReads(list)
      list.render(pass) { render =>
        for (i <- 1 to seen.bucketCount if seen.objectCountOf(i) > 0) {
          def bind(): Unit = scene.bindCasters(render, seen, i, pass.targets, draws.views(0), draws.drawn.buffer.address)

          if (seen.bucket(i).coverage.isSolid) {
            bind()
            render.drawIndirect(draws.commandsOf(0, i, isSwitching = false), draws.lengthOf(0, i, isSwitching = false))
          } else {
            assert(intercept[IllegalArgumentException](bind()).getMessage.nn.endsWith("are not in the pass of depth"))
          }
        }
      }
    }
    (floats(VulkanTestPictures.read(picture.depth.whole)), floats(VulkanTestPictures.read(map.whole)))
  }

  private def floats(bytes: Array[Byte]): ArraySeq[Float] = {
    val buffer = java.nio.ByteBuffer.wrap(bytes).nn.order(java.nio.ByteOrder.nativeOrder).nn.asFloatBuffer.nn
    ArraySeq.fill(bytes.length / 4)(buffer.get())
  }

  deviceTest("the depth is that of the displays from the same place, bit for bit, of all but blended things and markings, whose buckets are refused") {
    withScene(dark, new OneVersion(0), TestTypes.waving) { scene =>
      val waving = MaterialSlot("waving", Map("metres" -> 0.2), Map.empty)
      val states = ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5), MaterialState.Blended, MaterialState.Marking())
      val materials = for (state <- states; slot <- ArraySeq(null, waving); doubleSided <- ArraySeq(false, true)) yield {
        Material(s"$state $slot $doubleSided", state, doubleSided, baseColorMap = StreetShapes.leaves, slot = slot)
      }
      def load(material: Material): SceneModel = scene.load(ModelImport.prepare(Model(TestShapes.sphere(rings = 24), material), _.run(), ImportSettings(compress = false)))

      for ((material, i) <- materials.zipWithIndex) scene.add(load(material), ahead(12 + i % 3, x = 1.4 * i - 10.5))
      val (ofPicture, ofMap) = depths(scene)
      val differing = ofMap.indices.filter(i => ofMap(i) != ofPicture(i))
      assert(differing.isEmpty)
      assert(ofMap.count(_ > 0) > 1000)
    }
  }

  deviceTest("what is nearer than the near side of the map is pressed onto it") {
    withScene(dark, new OneVersion(0)) { scene =>
      scene.add(scene.load(Model(TestShapes.wall(1), Material("near"))), ahead(viewpoint.groups(0).cameras(0).near / 2))
      val (ofPicture, ofMap) = depths(scene)
      assert(ofPicture.forall(_ == 0) && ofMap.forall(_ == 1))
    }
  }

  deviceTest("a map the scene is not prepared for is refused") {
    withScene(dark, new OneVersion(0)) { scene =>
      scene.add(scene.load(Model(TestShapes.wall(1), Material("wall"))), ahead(3))
      val message = intercept[IllegalStateException](depths(scene, isPrepared = false)).getMessage.nn
      assert(message.startsWith("no pipelines draw the material type 'standard' into D32Float, samples: 1, layers: 1: `prepare` makes them"), message)
    }
  }

  deviceTest("types that are loaded later have the pipelines of maps too, and those have no colour") {
    withScene(dark, new OneVersion(0), TestTypes.waving) { scene =>
      val formats = VulkanTargetFormats(ArraySeq.empty, HdrPicture.depthFormat)
      scene.prepare(formats)
      scene.load(Model(TestShapes.wall(1), Material("wave", slot = MaterialSlot("waving", Map("metres" -> 0.2), Map.empty))))
      for (name <- ArraySeq(MaterialTable.standard, "waving")) assert(scene.pipelines.materials.prepare(name, formats).size == 4)
    }
  }
}
