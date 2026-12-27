package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.GpuPlaces.wholeMetres
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.light.shadow.{KeptMapRow, LampMapRow, PlacedRows, PlaceRowsPush}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanDevice, VulkanProgram}

import scala.collection.immutable.ArraySeq

/** Counts the places of kept rows from the origin of a frame, on the GPU: the loop would write all of them at each metre of the way, and the shader of a surface
 * has no register to spare for it. */
final class MapRowPlacer(compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val program: VulkanProgram = compiler.computeProgram("lamps/place", MapRowPlacer.shader)

  private[light] def place(list: VulkanCommandList, kept: GpuAddress[KeptMapRow], count: Int, origin: Pga3dPoint, into: PlacedRows): GpuAddress[LampMapRow] = {
    into.reserve(list, count)
    list.writes(into.placed.buffer).compute("lamps/place") { compute =>
      compute.bind(program)
      compute.push(PlaceRowsPush(origin.wholeMetres, count, kept, into.placed.buffer.output))
      compute.dispatch(Math.ceilDiv(count, MapRowPlacer.group), 1, 1)
    }
    // who reads what a copy has written needs no declaration
    list.copy(into.placed, into.shown)
    into.shown.buffer.address
  }

  override def close(): Unit = program.close()
}


private[light] object MapRowPlacer {
  private inline val group = 64

  val shader: GlslPiece = new GlslPiece("place_rows", ArraySeq(GpuStruct[PlaceRowsPush]),
    s"""// gives: void main()
       |// takes: places
       |layout(local_size_x = $group) in;
       |layout(push_constant) uniform Push { PlaceRowsPush push; };
       |
       |void main() {
       |  uint i = gl_GlobalInvocationID.x;
       |  if (i >= push.count) return;
       |  KeptMapRow kept = push.kept.at[i];
       |  kept.row.from = nearOrigin(kept.metres, kept.inside, push.origin);
       |  push.placed.at[i] = kept.row;
       |}
       |""".stripMargin, ViewGlsl.places)
}
