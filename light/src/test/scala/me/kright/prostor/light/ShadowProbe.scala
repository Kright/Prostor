package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq

/** @param place    of the world
 *  @param triangle its normal, zero in the air
 *  @param number   of a light */
final case class ProbedPlace(place: Pga3dPoint, triangle: Pga3dVector, number: Int = 0)


/** @param place from the origin of the frame */
final case class ProbeRow(place: Pga3dVector, number: Int, triangle: Pga3dVector, pad: Pad[4] = Pad()) derives GpuStruct

final case class ProbePush(from: GpuAddress[ProbeRow], light: GpuUntypedAddress, to: GpuOutput[Float], count: Int, pad: Pad[4] = Pad()) derives GpuStruct


/** What share of a light gets to places.
 *
 * @param call of a function like `sunShare`, which `piece` gives */
final class ShadowProbe(compiler: ShaderCompiler, call: String, piece: GlslPiece)(using VulkanDevice) extends AutoCloseable {
  private val program = compiler.computeProgram(s"test/$call", new GlslPiece(s"ask_$call", ArraySeq(GpuStruct[ProbePush]),
    s"""layout(local_size_x = 64) in;
       |layout(push_constant) uniform Push { ProbePush push; };
       |void main() {
       |  int i = int(gl_GlobalInvocationID.x);
       |  if (i >= push.count) return;
       |  ProbeRow from = push.from.at[i];
       |  push.to.at[i] = $call(push.light, from.number, from.place, from.triangle);
       |}
       |""".stripMargin, piece))
  private val most = 100_000
  private val to = new VulkanBuffer[Float]("test/shares", most)
  private val readback = new VulkanReadback("test/shares", to.all.bytes)
  private var count = 0

  def ask(list: VulkanCommandList, light: GpuUntypedAddress, origin: Pga3dPoint, places: ArraySeq[ProbedPlace]): Unit = {
    require(places.size <= most)
    count = places.size
    if (count > 0) {
      val from = list.write(count)(i => ProbeRow(places(i).place - origin, places(i).number, places(i).triangle))
      list.writes(to).compute("ask") { compute =>
        compute.bind(program)
        compute.push(ProbePush(from, light, to.output, count))
        compute.dispatch((count + 63) / 64, 1, 1)
      }
      list.read(to.all, readback)
    }
  }

  /** once the list is submitted */
  def shares(): ArraySeq[Double] = if (count == 0) ArraySeq.empty else {
    val found = readback.await()
    ArraySeq.tabulate(count)(i => found.getAtIndex(ValueLayout.JAVA_FLOAT, i).toDouble)
  }

  override def close(): Unit = {
    readback.close()
    to.close()
    program.close()
  }
}
