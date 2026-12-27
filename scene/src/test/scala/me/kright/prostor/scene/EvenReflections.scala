package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** A world of `nits` all around, for what is of the type `even`. */
final class EvenReflections(nits: Double) extends SceneReflections {
  override def glsl(surfaceLight: GlslPiece, lens: GlslPiece): GlslPiece = new GlslPiece("even_reflections", ArraySeq.empty,
    s"""const bool seesLights = false;
       |vec3 mirroredLight(Surface s, SurfacePoint at, Reflector r, vec3 triangle, float roughness) { return vec3($nits); }
       |""".stripMargin, surfaceLight)

  override val types: ArraySeq[MaterialType[?]] = ArraySeq(MaterialType[Tiled]("even",
    "Surface surface(SurfacePoint at, MaterialRow row, Tiled own) { return standardSurface(at, row); }", isTraced = true)((_, _) => Tiled(0)))

  override def isPossible(device: VulkanDevice): Boolean = true
}
