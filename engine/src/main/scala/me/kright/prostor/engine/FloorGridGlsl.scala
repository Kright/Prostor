package me.kright.prostor.engine

import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** The shader of [[FloorGrid]]. */
object FloorGridGlsl {
  val fragment: GlslPiece = new GlslPiece("floor_grid.frag", ArraySeq(GpuStruct[FloorGridPush]), GlslPiece.resource(FloorGridGlsl.getClass, "floor_grid.frag"), ViewGlsl.signal, ViewGlsl.table)
}
