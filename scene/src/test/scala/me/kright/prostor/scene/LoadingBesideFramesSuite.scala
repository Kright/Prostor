package me.kright.prostor.scene

import me.kright.prostor.model.Material
import me.kright.prostor.scene.gpu.MaterialTable
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class LoadingBesideFramesSuite extends SceneTablesSuite {
  private val loadedBytes = 1 << 20
  private val slack = 1 << 16

  override protected def needs: VulkanNeeds = VulkanNeeds(loadedBytes = loadedBytes)

  /** @return the most bytes of uploads in a submit that the loader waited for */
  private def mostUploaded(load: => Unit)(using VulkanDevice): Long = withScope { scope =>
    val frames = scope(new VulkanTestFrames)
    val loader = new VulkanTestThread("loader")(load)
    while (loader.thread.isAlive) {
      Thread.sleep(10)
      frames.frame()
    }
    loader.join()
    frames.mostUploaded()
  }

  deviceTest("images of a loader go to the device by loadedBytes a frame, and are whole") {
    withScope { scope =>
      val materials = scope(new MaterialTable(glsl, small))
      val random = new Random(1)
      val made = ArraySeq.tabulate(8)(i => Material(s"$i", baseColorMap = TestParts.texture(TestParts.image(random, s"$i", 512, 512, srgb = true))))
      var added = ArraySeq.empty[SceneMaterial]
      assert(mostUploaded { added = made.map(materials.add(_)) } <= loadedBytes + slack)
      for ((material, entry) <- made.zip(added)) {
        requireTexture(records(materials.rows, entry.number, 1).head.baseColorMap, material.baseColorMap.nn, VulkanFormat.Rgba8Srgb)
      }
    }
  }

  deviceTest("a mesh larger than that goes by pieces of 4 MB, and is whole") {
    withScope { scope =>
      val geometry = scope(new GeometryPool(glsl, small))
      val mesh = TestParts.mesh(new Random(1), "large", vertexCount = 800_000)
      var pooled: PooledMesh | Null = null
      assert(mostUploaded { pooled = geometry.take(mesh) } <= (4 << 20) + slack)
      requireInPool(geometry, pooled.nn)
    }
  }
}
