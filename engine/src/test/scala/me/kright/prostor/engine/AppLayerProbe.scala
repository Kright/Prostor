package me.kright.prostor.engine

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.vulkan.{VulkanInstance, VulkanValidation}

import scala.util.Using

/** another process of [[AppLayerSuite]], whose environment has no newer validation layer than that of the system */
object AppLayerProbe {
  /** the system has no old layer */
  val cannot = 3

  def main(args: Array[String]): Unit = {
    val refusal = VulkanInstance.refusal(VulkanValidation.Core)
    if (refusal != null) end(refusal)
    Using.resource(new ProstorApp("old layer", 64, 64, new HeadlessRun(frames = 3), validation = VulkanValidation.Core, cache = null, tell = println(_))) { app =>
      if (app.instance.lessValidation == null) end("the layer of the system is no old one")
      while (app.nextFrame()) app.draw(app.look(Pga3dMotor.id))
    }
  }

  private def end(why: String): Unit = {
    println(why)
    System.exit(cannot)
  }
}
