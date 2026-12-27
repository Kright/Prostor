package me.kright.prostor.view

import me.kright.prostor.glsl.{Answer, GlslPiece}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuArray, GpuStruct}

import scala.collection.immutable.ArraySeq
import scala.reflect.ClassTag

/** Functions of GLSL run on every device of this computer. */
trait GlslDeviceSuite extends VulkanGlslSuite {
  /** `to`, an expression of GLSL, for each of `inputs`, called `from` there */
  protected inline def shaded[From, To](inputs: ArraySeq[From], to: String, uses: GlslPiece*)
                                       (using GpuStruct[From], GpuStruct[To], ClassTag[To], VulkanDevice): ArraySeq[To] = {
    given push: GpuStruct[RunPush[From, To]] = GpuStruct.derived

    withScope { scope =>
      val from = scope(new VulkanBuffer[From]("test/from", inputs.size))
      val made = scope(new VulkanBuffer[To]("test/to", inputs.size))
      val readback = scope(new VulkanReadback("test/readback", made.all.bytes))
      val program = scope(computeProgram(shaderOf(push, GpuStruct[From].kind.glsl, to, uses)))
      device.uploads.write(from.all)(i => inputs(i))
      device.queue.run("test/run") { list =>
        list.writes(made).compute("run") { compute =>
          compute.bind(program)
          compute.push(RunPush[From, To](from.address, made.output, inputs.size))
          compute.dispatch(VulkanGlslSuite.groups(inputs.size), 1, 1)
        }
        list.read(made.all, readback)
      }
      val found = GpuArray[To](readback.await())
      ArraySeq.tabulate(inputs.size)(i => found(i))
    }
  }

  /** the same for an expression that is a `vec4` */
  protected inline def answers[From](inputs: ArraySeq[From], expression: String, uses: GlslPiece*)
                                    (using GpuStruct[From], VulkanDevice): ArraySeq[Answer] = {
    shaded[From, Answer](inputs, s"answerOf($expression)", (uses :+ Answer.glsl)*)
  }

  /** @param shader a whole one, with its `main` */
  protected def computeProgram(shader: GlslPiece)(using VulkanDevice): VulkanProgram = {
    new VulkanProgram(s"test/${shader.name}", ArraySeq(glsl.compile(VulkanShaderStage.Compute, shader.source, shader.name)))
  }

  /** @param push has `from`, `to` and `count` */
  protected def shaderOf(push: GpuStruct[?], from: String, to: String, uses: Seq[GlslPiece]): GlslPiece = {
    new GlslPiece("run", ArraySeq(push),
      s"""layout(local_size_x = 64) in;
         |layout(push_constant) uniform Push { ${push.kind.glsl} push; };
         |void main() {
         |  int i = int(gl_GlobalInvocationID.x);
         |  if (i >= push.count) return;
         |  $from from = push.from.at[i];
         |  push.to.at[i] = $to;
         |}
         |""".stripMargin, uses*)
  }
}
