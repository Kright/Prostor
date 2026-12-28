package me.kright.prostor.engine

import me.kright.prostor.scene.MaterialType
import me.kright.prostor.view.{ClearNoon, Environment, Radiance}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

trait ExampleTests extends ProstorAppTests {
  protected def exampleApp(card: VulkanPhysicalDevice, run: HeadlessRun, environment: Environment = ClearNoon(), types: ArraySeq[MaterialType[?]] = ArraySeq.empty): ProstorApp =
    new ProstorApp("test", 480, 270, run, environment = environment, types = types, validation = VulkanValidation.Core, card = sameAs(card), cache = null)

  protected def isRed(light: Radiance): Boolean = light.r > 3 * light.b
}
