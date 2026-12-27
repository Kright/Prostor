package me.kright.prostor.vulkan

import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

trait VulkanGlslSuite extends VulkanDeviceSuite {
  protected val glsl = new ShadercCompiler

  override def afterAll(): Unit = {
    try glsl.close() finally super.afterAll()
  }

  /** @param text the whole shader but for its first line */
  protected def computeProgram(text: String)(using VulkanDevice): VulkanProgram = {
    new VulkanProgram("test/program", ArraySeq(glsl.compile(VulkanShaderStage.Compute, s"#version 460\n$text", "test.comp")))
  }

  /** a shader with the push constants `push` and the table, 64 invocations in a group */
  protected def pushing[Push](main: String, functions: String = "")(using push: GpuStruct[Push]): String = {
    s"""${push.glsl}
       |${VulkanTable.glsl}
       |layout(local_size_x = 64) in;
       |layout(push_constant) uniform Push { ${push.kind.glsl} push; };
       |$functions
       |void main() {
       |  int i = int(gl_GlobalInvocationID.x);
       |  $main
       |}
       |""".stripMargin
  }
}


object VulkanGlslSuite {
  /** `to` is `from` and `added`, number by number */
  val add: String = "if (i < push.count) push.to.at[i] = push.from.at[i] + push.added;"

  def groups(count: Int): Int = (count + 63) / 64
}
