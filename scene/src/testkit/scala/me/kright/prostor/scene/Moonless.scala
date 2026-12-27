package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.*
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import scala.collection.immutable.ArraySeq

/** a sky without lights */
final class Moonless(sky: Radiance) extends Environment {
  private val plain = new PlainEnvironment(sky, sky, DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))

  override val glsl: GlslPiece = plain.glsl

  override def lights: ArraySeq[DirectionalLight] = ArraySeq.empty

  override def below: Environment | Null = null

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = plain.write(list, viewpoint)
}
