package me.kright.prostor.raytracing

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.LodVersion
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuUntypedAddress, Pad}

import scala.collection.immutable.ArraySeq

/** What the shaders of [[RayReflections]] read of a list, by the settings of [[SceneRays]].
 *
 * @param through the structure
 * @param indices of 32 bits, or two of 16 in each */
private[raytracing] final case class RayFrame(through: GpuUntypedAddress, indices: GpuAddress[Int], versions: GpuAddress[LodVersion],
                                              rays: Int, turns: Int, metres: Float, mostRoughness: Float, leastShare: Float, pad: Pad[4] = Pad()) derives GpuStruct


private[raytracing] object RayFrame {
  val glsl: GlslPiece = new GlslPiece("ray_frame", ArraySeq(GpuStruct[RayFrame]),
    s"""// gives: RayFrame rayFrameAt(uvec2 reflections)
       |#extension GL_EXT_ray_query : require
       |layout(buffer_reference, std430, buffer_reference_align = ${GpuStruct[RayFrame].kind.align}) readonly buffer RayFrameAt { RayFrame at; };
       |RayFrame rayFrameAt(uvec2 reflections) { return RayFrameAt(reflections).at; }
       |""".stripMargin)
}
