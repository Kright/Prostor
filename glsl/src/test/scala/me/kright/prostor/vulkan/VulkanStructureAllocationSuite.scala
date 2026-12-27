package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class VulkanStructureAllocationSuite extends VulkanRays, VulkanAllocationTests {
  deviceTest("a frame that builds triangles and the instances over them again allocates nothing once warm") {
    withScope { scope =>
      val positions = scope(new VulkanBuffer[FloatPoint]("test/positions", 3))
      val indices = scope(new VulkanIndexBuffer("test/indices", VulkanIndexType.UInt16, 3))
      val memory = scope(new VulkanStructureMemory("test/memory"))
      val builder = scope(new VulkanStructureBuilder("test/builder"))
      val bottom = scope(VulkanStructure.ofTriangles("test/bottom", memory, most = 1, vertices = 3, VulkanIndexType.UInt16))
      val top = scope(VulkanStructure.ofInstances("test/top", memory, most = 1))
      val instances = scope(new VulkanBuffer[VulkanStructureInstance]("test/instances", 1))
      device.uploads.write(positions.all)(i => FloatPoint((i % 2).toFloat, (i / 2).toFloat, 0f))
      device.uploads.write(indices.all)(ArraySeq(0, 1, 2))
      device.uploads.write(instances.all)(_ => instanceAt(0, 0, 0, index = 0, bottom))

      requireQuiet { _ =>
        device.queue.run("test/frame") { list =>
          list.build("bottom", builder)(_.triangles(bottom, positions, 0, 3, indices.all))
          list.build("top", builder)(_.instances(top, instances, 1))
        }.await()
      }
    }
  }
}
