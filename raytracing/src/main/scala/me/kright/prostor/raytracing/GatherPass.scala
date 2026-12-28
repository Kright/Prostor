package me.kright.prostor.raytracing

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.*
import me.kright.prostor.scene.cull.{ChosenVersion, ObjectGroups, VersionMade}
import me.kright.prostor.scene.gpu.ObjectBounds
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import scala.collection.immutable.ArraySeq

/** Writes what is around a viewpoint as instances of a top structure: of each version that is drawn and has a structure one. */
private[raytracing] final class GatherPass(compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val program = scope.addOrCloseScope(compiler.computeProgram("rays/gather", GatherPass.shader))
  private val count = scope.addOrCloseScope(new VulkanBuffer[Int]("rays/count", 1))

  /** @param kinds   of [[RayThing.kindOf]] by the number of a bucket
   *  @param bottoms by the number of a version
   *  @param into    its first `room` places: the versions that have a structure, and after them no instances */
  def record(list: VulkanCommandList, seen: SceneSelection, metres: Double, kinds: GpuAddress[Int], bottoms: VulkanBuffer[VersionMade],
             into: VulkanBuffer[VulkanStructureInstance], room: Int): Unit = {
    val buffers = seen.buffers
    val chosen = seen.chosen.buffer
    val viewpoint = seen.viewpoint
    list.clear(into, first = 0, room)
    list.clear(count, first = 0, 1)
    list.reads(buffers.bounds).reads(buffers.places).reads(chosen).reads(bottoms).writes(count).writes(into).compute("rays/gather") { compute =>
      compute.bind(program)
      compute.push(GatherPush(
        origin = viewpoint.origin.wholeMetres,
        objects = seen.objectCount,
        eye = viewpoint.position - viewpoint.origin,
        metres = metres.toFloat,
        bounds = buffers.bounds.address,
        places = buffers.places.address,
        chosen = chosen.address,
        bottoms = bottoms.address,
        kinds = kinds,
        count = count.output,
        instances = into.output,
        room = room))
      ObjectGroups.dispatch(compute, seen.objectCount)
    }
  }

  override def close(): Unit = scope.close()
}


private[raytracing] object GatherPass {
  val shader: GlslPiece = new GlslPiece("gather_rays.comp", ArraySeq(GpuStruct[GatherPush]),
    s"""// gives: void main()
       |// takes: chosen_version, object_bounds, object_groups, places, ray_thing, shown_side
       |const int rayKind = ${ViewKind.Ray.bit};
       |""".stripMargin + GlslPiece.resource(classOf[GatherPass], "gather.glsl"),
    ObjectGroups.glsl, ObjectBounds.glsl, ChosenVersion.glsl, ViewGlsl.places, SceneGlsl.shownSide, RayThing.glsl)
}
