package me.kright.prostor.glsl

import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.{read, withScope}
import me.kright.prostor.vulkan.struct.{GpuOutput, GpuStruct}

import scala.collection.immutable.ArraySeq

final case class FillPush(values: GpuOutput[Int], first: Int, count: Int) derives GpuStruct

class ShadercReadmeSuite extends VulkanDeviceSuite {
  deviceTest("the example of the README") {
    withScope { scope =>
      val glsl = scope(new ShadercCompiler)
      val text =
        s"""#version 460
           |${GpuStruct[FillPush].glsl}
           |layout(local_size_x = 64) in;
           |layout(push_constant) uniform Push { FillPush push; };
           |void main() {
           |  int i = int(gl_GlobalInvocationID.x);
           |  if (i < push.count) push.values.at[i] = push.first + i;
           |}""".stripMargin
      val fill = scope(new VulkanProgram("numbers/fill", ArraySeq(glsl.compile(VulkanShaderStage.Compute, text, "fill.comp"))))

      val numbers = scope(new VulkanBuffer[Int]("numbers/all", 100))
      device.queue.run("numbers") { list =>
        list.writes(numbers).compute("fill") { compute =>
          compute.bind(fill)
          compute.push(FillPush(numbers.output, first = 5, count = 100))
          compute.dispatch(2, 1, 1)
        }
      }
      assert(read(numbers.all) == Seq.tabulate(100)(i => 5 + i))
    }
  }
}
