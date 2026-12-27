package me.kright.prostor.view

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuUntypedAddress
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

class EnvironmentStackSuite extends GlslDeviceSuite {
  private final class Told(name: String, override val below: Environment | Null, told: ArrayBuffer[String], refuses: Boolean = false) extends OpenableEnvironment {
    override val glsl: GlslPiece = PlainEnvironment.glsl
    override def lights: ArraySeq[DirectionalLight] = ArraySeq.empty
    override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = GpuUntypedAddress(0)
    override def expose(white: Double): Unit = told += s"$name $white"
    override def close(): Unit = told += s"$name closed"

    override def open(compiler: ShaderCompiler, top: Environment)(using VulkanDevice): Unit = {
      if (refuses) throw new IllegalStateException(s"$name refuses")
      told += s"$name under ${top.asInstanceOf[Told].named}"
    }

    def named: String = name
  }

  /** what a program writes, which says no more than it has to */
  private final class Silent(override val below: Environment) extends Environment {
    override val glsl: GlslPiece = below.glsl
    override def lights: ArraySeq[DirectionalLight] = below.lights
    override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = below.write(list, viewpoint)
  }

  deviceTest("each of a stack is opened, told and closed, the lowest first and closed last, whatever stands between them") {
    val told = ArrayBuffer[String]()
    val sky = new Told("sky", null, told)
    val stack = new EnvironmentStack(new Told("smoke", new Silent(sky), told))
    stack.open(glsl)
    stack.expose(2)
    stack.close()
    stack.close()
    assert(told == ArrayBuffer("sky under smoke", "smoke under smoke", "sky 2.0", "smoke 2.0", "smoke closed", "sky closed"))
    assert(stack.all.size == 3 && (stack.find[Silent].nn.below eq sky) && stack.find[PlainEnvironment] == null)
  }

  deviceTest("if one refuses to open, those that were opened are closed, and no other") {
    val told = ArrayBuffer[String]()
    val stack = new EnvironmentStack(new Told("top", new Told("smoke", new Told("sky", null, told), told, refuses = true), told))
    assert(intercept[IllegalStateException](stack.open(glsl)).getMessage == "smoke refuses")
    assert(told == ArrayBuffer("sky under top", "sky closed"))
  }
}
