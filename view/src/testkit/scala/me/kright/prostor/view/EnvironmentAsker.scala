package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.{Answer, GlslPiece}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

/** @param place  in metres from the origin of the frame; the second place of a way is `metres` from it along `direction` */
final case class SkyQuestion(direction: Pga3dVector, roughness: Float = 0f, place: Pga3dVector = Pga3dVector.zero, metres: Float = 0f) derives GpuStruct

final case class SkyPush(sky: GpuUntypedAddress, from: GpuAddress[SkyQuestion], to: GpuOutput[Answer], count: Int, first: Int) derives GpuStruct

/** The functions of an environment, asked by the CPU.
 *
 * @param answer a `vec4` of GLSL for a [[SkyQuestion]] called `from`; the data are `push.sky` */
final class EnvironmentAsker(compiler: ShaderCompiler, environment: Environment, answer: String)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val program = {
    val shader = new GlslPiece("ask", ArraySeq(GpuStruct[SkyPush]),
      s"""layout(local_size_x = 64) in;
         |layout(push_constant) uniform Push { SkyPush push; };
         |void main() {
         |  int i = int(gl_GlobalInvocationID.x);
         |  if (i >= push.count) return;
         |  SkyQuestion from = push.from.at[i];
         |  push.to.at[push.first + i] = answerOf($answer);
         |}
         |""".stripMargin, EnvironmentGlsl.throughAir(environment.glsl), Answer.glsl)
    scope(new VulkanProgram("test/ask", ArraySeq(shader.compile(compiler, VulkanShaderStage.Compute))))
  }

  def ask(questions: ArraySeq[SkyQuestion], origin: Pga3dPoint = Pga3dPoint(0, 0, 0)): ArraySeq[Pga3dVector] = {
    askFrom(ArraySeq(TestCameras.at(origin)), questions).head
  }

  /** the same for several viewpoints in one list, the answers for each of them */
  def askFrom(viewpoints: ArraySeq[Viewpoint], questions: ArraySeq[SkyQuestion]): ArraySeq[ArraySeq[Pga3dVector]] = withScope { ofCall =>
    val from = ofCall(new VulkanBuffer[SkyQuestion]("test/questions", questions.size))
    val to = ofCall(new VulkanBuffer[Answer]("test/answers", questions.size * viewpoints.size))
    val readback = ofCall(new VulkanReadback("test/readback", to.all.bytes))
    device.uploads.write(from.all)(i => questions(i))
    device.queue.run("test/sky") { list =>
      val data = viewpoints.map(environment.write(list, _))
      list.writes(to).compute("ask") { compute =>
        compute.bind(program)
        for (i <- data.indices) {
          compute.push(SkyPush(data(i), from.address, to.output, questions.size, first = i * questions.size))
          compute.dispatch(VulkanGlslSuite.groups(questions.size), 1, 1)
        }
      }
      list.read(to.all, readback)
    }
    val found = GpuArray[Answer](readback.await())
    viewpoints.indices.map(o => ArraySeq.tabulate(questions.size)(i => found(o * questions.size + i).xyz)).to(ArraySeq)
  }

  override def close(): Unit = scope.close()
}


object EnvironmentAsker {
  inline val through = "vec4(sunThrough(push.sky, from.place))"
  inline val radiance = "vec4(skyRadiance(push.sky, from.place, from.direction, from.roughness), 0.0)"
  /** as the background asks */
  inline val behind = "vec4(skyBehind(push.sky, from.place, from.direction), 0.0)"
  inline val illuminance = "vec4(skyIlluminance(push.sky, from.direction), 0.0)"
  /** of a black thing */
  inline val air = "vec4(throughAir(push.sky, vec3(0.0), from.place, from.place + from.direction * from.metres), 0.0)"
  /** what is left of a thing of 1 cd/m2 */
  inline val left = "vec4(throughAir(push.sky, vec3(1e6), from.place, from.place + from.direction * from.metres) - " +
    "throughAir(push.sky, vec3(0.0), from.place, from.place + from.direction * from.metres), 0.0) * 1e-6"
}
