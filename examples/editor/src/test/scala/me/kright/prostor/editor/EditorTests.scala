package me.kright.prostor.editor

import me.kright.prostor.engine.{ProstorAppTests, TestCarFile}
import me.kright.prostor.view.Radiance
import me.kright.prostor.vulkan.VulkanPhysicalDevice

import java.nio.file.{Files, Path}
import scala.util.Using

trait EditorTests extends ProstorAppTests {
  private lazy val folder = Files.createDirectories(Path.of("target", "edited"))

  /** a red car in a folder of its own */
  protected def carFile(): Path = TestCarFile.write(Files.createTempDirectory(folder, "car").resolve("car.gltf"))

  /** a folder of its own */
  protected def newFolder(): Path = Files.createTempDirectory(folder, "scene")

  protected def editing(card: VulkanPhysicalDevice, file: Path = carFile(), models: Path = folder)(body: EditorHand => Unit): Unit =
    Using.resource(new EditorHand(sameAs(card), EditorOptions(file, models, isLaptop = false)))(body)

  protected def isRed(light: Radiance): Boolean = light.r > 3 * light.g && light.r > 3 * light.b

  protected def isGreen(light: Radiance): Boolean = light.g > 2 * light.r && light.g > 2 * light.b
}
