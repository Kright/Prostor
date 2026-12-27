package me.kright.prostor.scene.question

import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.{CoveringProgram, GlslPiece}
import me.kright.prostor.scene.{GpuViewStop, SceneView}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuTextureArray, Pad}

import scala.collection.immutable.ArraySeq

/** where and how [[SceneViews.paint]] shows the numbers */
private[scene] final case class ViewPlace(x: Int, y: Int, scale: Float, opacity: Float, signal: Int, paper: Float) derives GpuStruct


/** @param count of `stops`, 0 for numbers that are a colour
 *  @param isSum 1 for a sum over all that lies in a sample */
private[scene] final case class PaintPush(stops: GpuAddress[GpuViewStop], numbers: GpuTextureArray, count: Int, place: ViewPlace, isSum: Int, pad: Pad[4] = Pad()) derives GpuStruct


/** Numbers into the colours of their [[SceneView]]. */
private[scene] final class ViewPainter(compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val program = new CoveringProgram("scene/view", ViewPainter.fragment, compiler, VulkanPipelineState(depthCompare = VulkanCompare.Always, depthWrite = false, blend = VulkanBlend.Alpha))

  def prepare(shown: VulkanTargetFormats): Unit = program.prepare(shown)

  def paint(list: VulkanCommandList, pass: VulkanRenderPass, numbers: GpuTextureArray, view: SceneView, place: ViewPlace): Unit = {
    val stops = view.stops
    // a push refuses 0
    val colors = list.write(Math.max(stops.length, 1))(i => if (stops.isEmpty) GpuViewStop(0, 0, 0, 0) else GpuViewStop(stops(i)))
    list.render(pass)(render => program.draw(render)(PaintPush(colors, numbers, stops.length, place, if (view.isSum) 1 else 0)))
  }

  override def close(): Unit = program.close()
}


private[scene] object ViewPainter {
  val fragment: GlslPiece = new GlslPiece("view_paint.frag", ArraySeq(GpuStruct[PaintPush]), GlslPiece.resource(ViewPainter.getClass, "view_paint.frag.glsl"), ViewGlsl.signal, ViewGlsl.table)
}
