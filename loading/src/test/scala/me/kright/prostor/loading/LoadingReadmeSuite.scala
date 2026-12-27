package me.kright.prostor.loading

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.gltf.{ComponentType, GltfBuilder}
import me.kright.prostor.importer.{ModelCache, TestFolders}
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.{OneVersion, SceneSuite}
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.nio.file.{Files, Path}
import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq

class LoadingReadmeSuite extends SceneSuite {
  displaysTest("a loop of one's own shows a box till the model of a file is there") {
    val folder = Files.createTempDirectory("prostor-loading").nn
    try {
      val file = Files.write(folder.resolve("car.glb"), triangle).nn
      withScene(daylight, new OneVersion(0)) { scene =>
        withScope { scope =>
          val places = FlatArray.from(ArraySeq(Placement.id))
          val exposure = 0.001
          val works = scope(new LoopWorks(ForkJoinPool.commonPool))
          val loader = new ModelLoader(scene, works, cache = new ModelCache(folder))
          val car = loader.load(file, places)
          assert(!car.isLoaded && scene.roots.contains(car.root) && works.loading.isGoingOn)

          val until = System.nanoTime + 20_000_000_000L
          def isRunning: Boolean = !car.isLoaded && System.nanoTime < until
          def drawFrame(): Unit = Thread.sleep(1)
          while (isRunning) {
            works.update()
            loader.update()
            loader.expose(exposure)
            drawFrame()
          }
          assert(car.isLoaded && car.model.nn.materials.size == 1 && !works.loading.isGoingOn)
        }
      }
    } finally TestFolders.delete(folder)
  }

  private def triangle: Array[Byte] = {
    val file = new GltfBuilder
    val corners = file.accessor("VEC3", ComponentType.Float, Array(0, 0, 5, 1, 0, 5, 0, 1, 5))
    file.glb(s""""scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0,"name":"body"}],"meshes":[{"primitives":[{"attributes":{"POSITION":$corners}}]}]""")
  }
}
