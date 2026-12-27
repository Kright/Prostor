package me.kright.prostor.scene

import me.kright.prostor.scene.pipeline.MaterialPipelines
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.vulkan.{VulkanAllocationTests, VulkanPipeline}
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class MaterialPipelinesAllocationSuite extends MaterialSuite, VulkanAllocationTests {
  deviceTest("to find the pipelines of all buckets allocates nothing once warm") {
    withScope { scope =>
      val pipelines = scope(new MaterialPipelines(glsl, dark.glsl, PlainLighting, ArraySeq(TestTypes.tinted)))
      val formats = HdrPicture.formats(samples = 4)
      for (materialType <- pipelines.types; samples <- ArraySeq(1, 4)) pipelines.prepare(materialType.name, HdrPicture.formats(samples))
      val buckets = (for (materialType <- pipelines.types; coverage <- ArraySeq(MaterialCoverage.Opaque, MaterialCoverage.CutOut); sides <- ArraySeq(false, true)) yield {
        DrawBucket(materialType.name, coverage, sides, wideIndices = false)
      }).toArray
      val found = new Array[VulkanPipeline | Null](2 * buckets.length)

      def findAll(): Unit = {
        var i = 0
        while (i < buckets.length) {
          found(2 * i) = pipelines.depth(buckets(i), formats)
          found(2 * i + 1) = pipelines.color(buckets(i), formats)
          i += 1
        }
      }

      requireQuiet(_ => findAll())
      assert(found.forall(_ != null))
    }
  }
}
