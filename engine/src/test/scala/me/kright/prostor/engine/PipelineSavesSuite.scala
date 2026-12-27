package me.kright.prostor.engine

import me.kright.prostor.vulkan.VulkanNeeds

import java.nio.file.{Files, Path}
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

class PipelineSavesSuite extends ProstorAppTests {
  private def newFolder(): Path = Files.createTempDirectory(Files.createDirectories(Path.of("target", "pipelines")), "of")

  cardTest("a run that is not closed has its pipelines in the folder soon after its first frames") { card =>
    Using.resource(headlessApp(card, frames = Int.MaxValue, needs = VulkanNeeds(pipelineFolder = newFolder()))) { app =>
      app.scene
      val file = app.device.pipelineCache.file.nn
      val end = System.nanoTime() + 20_000_000_000L
      while (!Files.exists(file) && System.nanoTime() < end) {
        emptyTurn(app)
        Thread.sleep(10)
      }
      assert(Files.exists(file) && app.device.pipelineCache.unsaved == 0)
    }
  }

  cardTest("a folder that cannot be written into is told once, and the app goes on") { card =>
    val file = Files.writeString(newFolder().resolve("file"), "no folder")
    val told = ArrayBuffer[String]()
    Using.resource(new ProstorApp("test", 64, 64, new HeadlessRun(Int.MaxValue), needs = VulkanNeeds(pipelineFolder = file), card = sameAs(card), cache = null, tell = told += _)) { app =>
      app.scene
      val end = System.nanoTime() + 20_000_000_000L
      while (told.isEmpty && System.nanoTime() < end) {
        emptyTurn(app)
        Thread.sleep(10)
      }
      for (_ <- 0 until 5) emptyTurn(app)
      assert(told.size == 1 && told(0).startsWith("test: pipelines") && told(0).contains(file.toString), told)
    }
  }
}
