package me.kright.prostor.scene.bones

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{computeProgram, GeometryPool, GeometrySize, VertexPosition, VertexSurface}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuOutput, GpuStruct}

import scala.collection.immutable.ArraySeq

/** Bends the vertices of meshes by their bones, into the ranges that all draws and rays read. */
private[scene] final class BonesPass(geometry: GeometryPool, compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val program = compiler.computeProgram("bones", BonesPass.shader)

  /** in one bracket, or in none if no mesh has another pose that somebody may see */
  def record(list: VulkanCommandList, meshes: java.util.ArrayList[BentMesh]): Unit = {
    var some = false
    for (i <- FastRange(meshes.size)) some |= meshes.get(i).give(list)
    if (some) {
      val positions = geometry.positions.complete(list)
      val surfaces = geometry.surfaces.complete(list)
      val words = geometry.indices.complete(list)
      list.writes(positions).writes(surfaces).compute("bones") { compute =>
        compute.bind(program)
        for (i <- FastRange(meshes.size)) {
          val mesh = meshes.get(i)
          if (mesh.isGiven) dispatch(compute, mesh, positions, surfaces, words)
        }
      }
      for (i <- FastRange(meshes.size)) meshes.get(i).bones.forgetList()
    }
  }

  override def close(): Unit = program.close()

  private def dispatch(compute: VulkanComputeCommands, mesh: BentMesh, positions: VulkanBuffer[VertexPosition], surfaces: VulkanBuffer[VertexSurface],
                       words: VulkanIndexBuffer): Unit = {
    val streams = mesh.pooled.streams
    val total = mesh.pooled.vertexCount
    var done = 0
    while (done < total) {
      val count = Math.min(total - done, BonesPass.mostInDispatch)
      // no `var` goes into a push, for the code that writes one is a closure
      val firstBone = streams.firstBone + 4L * done
      val to = streams.ranges.firstVertex + done
      val from = to + total
      compute.push(BonesPush(
        restPositions = GpuAddress(positions.address.bits + from.toLong * GpuStruct.sizeOf[VertexPosition]),
        restSurfaces = GpuAddress(surfaces.address.bits + from.toLong * GpuStruct.sizeOf[VertexSurface]),
        bones = GpuAddress(words.address.bits + firstBone * GeometrySize.wordBytes),
        rows = mesh.rows,
        positions = GpuOutput(positions.output.bits + to.toLong * GpuStruct.sizeOf[VertexPosition]),
        surfaces = GpuOutput(surfaces.output.bits + to.toLong * GpuStruct.sizeOf[VertexSurface]),
        count = count,
        hasTangents = if (mesh.pooled.mesh.hasTangents) 1 else 0))
      compute.dispatch(Math.ceilDiv(count, BonesPass.groupSize), 1, 1)
      done += count
    }
  }
}


private[scene] object BonesPass {
  private inline val groupSize = 64
  /** 65 535 groups in a row are what every device has */
  private inline val mostInDispatch = 65_535 * groupSize

  val shader: GlslPiece = new GlslPiece("bones.comp", ArraySeq(GpuStruct[BonesPush]),
    s"""// gives: void main()
       |// takes: octahedral_packing, vertex_position, vertex_surface
       |layout(local_size_x = $groupSize) in;
       |layout(push_constant) uniform Push { BonesPush push; };
       |
       |void main() {
       |  int i = int(gl_GlobalInvocationID.x);
       |  if (i >= push.count) return;
       |
       |  uvec4 words = uvec4(push.bones.at[4 * i], push.bones.at[4 * i + 1], push.bones.at[4 * i + 2], push.bones.at[4 * i + 3]);
       |  vec4 shares = vec4(unpackUnorm2x16(words.z), unpackUnorm2x16(words.w));
       |  mat3x4 toNode = push.rows.at[words.x & 0xFFFFu].toNode * shares.x + push.rows.at[words.x >> 16].toNode * shares.y;
       |  if (words.w != 0u) toNode += push.rows.at[words.y & 0xFFFFu].toNode * shares.z + push.rows.at[words.y >> 16].toNode * shares.w;
       |
       |  vec3 place = vec4(positionOf(push.restPositions.at[i]), 1.0) * toNode;
       |  push.positions.at[i] = VertexPosition(place.x, place.y, place.z);
       |
       |  VertexSurface surface = push.restSurfaces.at[i];
       |  surface.normal = packedNormal(vec4(normalOf(surface), 0.0) * toNode);
       |  if (push.hasTangents != 0) surface.tangent = packedTangent(vec4(tangentOf(surface).xyz, 0.0) * toNode, surface.tangent);
       |  push.surfaces.at[i] = surface;
       |}
       |""".stripMargin, VertexPosition.glsl, VertexSurface.glsl, ViewGlsl.octahedralPacking)
}
