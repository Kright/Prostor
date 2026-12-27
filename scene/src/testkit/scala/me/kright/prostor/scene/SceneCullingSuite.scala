package me.kright.prostor.scene

import me.kright.prostor.view.Viewpoint
import me.kright.prostor.scene.cull.SceneCuller
import me.kright.prostor.scene.gpu.SceneTables
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

/** Scenes that are culled by the GPU and by the CPU. */
trait SceneCullingSuite extends SceneTablesSuite {
  protected val lods = new LodByError(pixels = 1.5, band = 0.25)

  protected def withCuller(body: (SceneTables, SceneCuller) => Unit)(using VulkanDevice): Unit = withTables { tables =>
    withScope(scope => body(tables, scope(new SceneCuller(tables, lods, glsl))))
  }

  protected def culled(culler: SceneCuller, viewpoint: Viewpoint, samples: Int = 4)(using VulkanDevice): Culled = {
    val views = CullView.ofDisplays(viewpoint)
    withScope { scope =>
      var readback: CulledReadback | Null = null
      device.queue.run("test/cull") { list =>
        val seen = culler.select(list, viewpoint)
        readback = new CulledReadback(scope, list, seen, culler.cull(list, seen, views, samples), views)
      }
      readback.nn.await()
    }
  }

  /** the versions, the bits, the commands and the objects of all lists are those that the CPU finds */
  protected def requireRight(tables: SceneTables, culled: Culled)(using VulkanDevice): Unit = {
    val expected = new CulledReference(tables, lods, culled)
    expected.requireVersions()
    expected.requireSeen()
    expected.requireLists(hasCount)
  }
}
