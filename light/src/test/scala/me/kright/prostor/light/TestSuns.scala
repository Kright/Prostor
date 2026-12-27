package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.*
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import scala.collection.immutable.ArraySeq

/** lights in clear air, without a sky */
final class TestSuns(var lights: ArraySeq[DirectionalLight]) extends Environment {
  override val glsl: GlslPiece = TestNight.clear.glsl

  override def below: Environment | Null = null

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = TestNight.clear.write(list, viewpoint)
}


object TestSuns {
  def sun(towards: Pga3dVector, lux: Double = 100_000): DirectionalLight = DirectionalLight(towards.normalizedByNorm, Illuminance(lux, lux, lux))

  /** @param height above the horizon, radians */
  def at(height: Double, side: Double = 0.7): Pga3dVector = {
    Pga3dVector(Math.cos(height) * Math.cos(side), Math.sin(height), Math.cos(height) * Math.sin(side))
  }
}
