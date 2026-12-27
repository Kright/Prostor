package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.cull.ErrorBound
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import scala.collection.immutable.ArraySeq

/** the version of all objects, whatever their distance */
final class OneVersion(var wanted: Double) extends LodRule[ErrorBound] {
  override val own: GpuStruct[ErrorBound] = GpuStruct[ErrorBound]
  override val glsl: GlslPiece = new GlslPiece("one_version", ArraySeq.empty,
    "float version(LodObject object, ErrorBound own) { return own.pixels; }", LodRule.glsl)

  override def write(list: VulkanCommandList): GpuAddress[ErrorBound] = list.write(ErrorBound(wanted.toFloat, 0))
}
