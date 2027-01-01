package me.kright.prostor.raytracing

import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.*
import me.kright.prostor.scene.gpu.ObjectExtra
import me.kright.prostor.vulkan.struct.GpuStruct
import me.kright.prostor.vulkan.{VulkanDevice, VulkanFeature}

import scala.collection.immutable.ArraySeq

/** For the `reflections` of a [[Scene]]: a [[RayMaterial]] and a [[MirrorMaterial]] without a picture mirror what [[SceneRays]] has gathered in the list. */
object RayReflections extends SceneReflections {
  override def glsl(surfaceLight: GlslPiece, lens: GlslPiece): GlslPiece = {
    new GlslPiece("ray_reflections", ArraySeq.empty, GlslPiece.resource(RayReflections.getClass, "rays.glsl"), surfaceLight, lens, RayFrame.glsl, ViewGlsl.places, ViewGlsl.views, SceneGlsl.position, VertexPosition.glsl, VertexSurface.glsl, VertexColor.glsl, ObjectExtra.glsl,
      SceneGlsl.shownSide, RayThing.glsl, RayStandIn.glsl)
  }

  override val types: ArraySeq[MaterialType[?]] = ArraySeq(RayMaterial.materialType, RayStandIn.materialType)

  override def sendsRays: Boolean = true

  override def isPossible(device: VulkanDevice): Boolean = device.has(VulkanFeature.RayQuery)
}
