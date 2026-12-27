package me.kright.prostor.view

import me.kright.gametools.flatarray.FlatBuffer
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** Lines in the world, some pixels wide at any distance: what a program shows of itself. They stay until [[clear]]. One thread at a time.
 *
 * @param hidden how much is seen of what lies behind things: 0 nothing, 1 as if there were none before it */
final class Lines(compiler: ShaderCompiler, var hidden: Double = 0)(using VulkanDevice) extends AutoCloseable {
  private val lines = FlatBuffer[Line](256)
  private val program = new VulkanProgram("lines", ArraySeq(
    LinesGlsl.vertex.compile(compiler, VulkanShaderStage.Vertex), LinesGlsl.fragment.compile(compiler, VulkanShaderStage.Fragment)))

  def size: Int = lines.size

  /** @param width in pixels; the ends are round */
  def add(from: Pga3dPoint, to: Pga3dPoint, color: LineColor, width: Double = 2): Unit = lines += Line(from, to, width, color.rgba)

  def clear(): Unit = lines.clear()

  /** Over what the picture holds, those behind things first, then in the order they were added, on every display of the viewpoint. Before `resolve`; they leave no depth. */
  def draw(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture): Unit = if (size > 0) {
    val origin = viewpoint.origin
    val written = list.write(size) { i =>
      val line = lines(i)
      GpuLine(line.from - origin, line.width.toFloat, line.to - origin, line.rgba.toInt)
    }
    for (i <- FastRange(viewpoint.groups.length)) {
      val group = viewpoint.groups(i)
      val views = group.write(list, origin, picture)
      list.render(picture.kept, group.x, group.y, group.width, group.height) { render =>
        def drawAll(state: VulkanPipelineState, share: Double): Unit = {
          render.bind(program.pipeline(state, picture.kept))
          render.push(LinesPush(views, written, group.x, group.y, group.width, group.height, share.toFloat))
          render.draw(vertices = 6 * size)
        }

        if (hidden > 0) drawAll(Lines.behind, hidden)
        drawAll(Lines.before, 1)
      }
    }
  }

  override def close(): Unit = program.close()
}


object Lines {
  private val before = VulkanPipelineState(VulkanCull.None, depthWrite = false, blend = VulkanBlend.Premultiplied)
  private val behind = before.copy(depthCompare = VulkanCompare.Less)
}
