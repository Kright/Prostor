package me.kright.prostor.raytracing

import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.*
import me.kright.prostor.scene.cull.{ChosenVersion, ObjectGroups}
import me.kright.prostor.scene.gpu.ObjectBounds
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** Writes what is around a viewpoint as instances of a top structure, and which versions they ask for. */
private[raytracing] final class GatherPass(compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val program = compiler.computeProgram("rays/gather", GatherPass.shader)

  /** @param bottoms by the number of a version
   *  @param stamps  as `bottoms`
   *  @param answer  see [[RayAnswer]]
   *  @param into    its first `room` places: the things that have a structure, and after them no instances */
  def record(list: VulkanCommandList, seen: SceneSelection, metres: Double, hasGlass: Boolean, bottoms: VulkanBuffer[RayBottomRow],
             stamps: VulkanBuffer[Int], answer: VulkanBuffer[Int], into: VulkanBuffer[VulkanStructureInstance], room: Int, time: Int): Unit = {
    val buffers = seen.buffers
    val chosen = seen.chosen.buffer
    val viewpoint = seen.viewpoint
    list.clear(into, first = 0, room)
    list.clear(answer, first = 0, RayAnswer.headerWords)
    list.reads(buffers.bounds).reads(buffers.places).reads(buffers.versions).reads(chosen).writes(stamps).writes(answer).writes(into).compute("rays/gather") { compute =>
      compute.bind(program)
      compute.push(GatherPush(
        origin = viewpoint.origin.wholeMetres,
        objects = seen.objectCount,
        eye = viewpoint.position - viewpoint.origin,
        metres = metres.toFloat,
        bounds = buffers.bounds.address,
        places = buffers.places.address,
        versions = buffers.versions.address,
        chosen = chosen.address,
        bottoms = bottoms.address,
        kinds = list.write(seen.bucketCount + 1)(bucket => if (bucket == 0) 0 else RayThing.kindOf(seen.bucket(bucket), hasGlass)),
        stamps = stamps.output,
        answer = answer.output,
        instances = into.output,
        room = room,
        time = time))
      ObjectGroups.dispatch(compute, seen.objectCount)
    }
  }

  override def close(): Unit = program.close()
}


private[raytracing] object GatherPass {
  val shader: GlslPiece = new GlslPiece("gather_rays.comp", ArraySeq(GpuStruct[GatherPush]),
    s"""// gives: void main()
       |// takes: chosen_version, object_bounds, object_groups, places
       |const int mostMissing = ${RayAnswer.mostMissing};
       |const int thingsWord = ${RayAnswer.thingsWord};
       |const int missingWord = ${RayAnswer.missingWord};
       |const int instancesWord = ${RayAnswer.instancesWord};
       |const int headerWords = ${RayAnswer.headerWords};
       |const int rayKind = ${ViewKind.Ray.bit};
       |""".stripMargin + GlslPiece.resource(classOf[GatherPass], "gather.glsl"),
    ObjectGroups.glsl, ObjectBounds.glsl, ChosenVersion.glsl, ViewGlsl.places)
}
