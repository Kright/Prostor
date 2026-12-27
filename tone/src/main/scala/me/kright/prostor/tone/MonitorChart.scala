package me.kright.prostor.tone

import me.kright.prostor.view.{EyeField, EyeScreen, HdrPicture, Viewpoint}
import me.kright.prostor.glsl.CoveringProgram
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, Pad}

import scala.collection.immutable.ArraySeq

/**
 * A picture by which a player tells how monitors stand: rings and lines by the angles from the eye, over all displays of a viewpoint. To an eye that is
 * where it is said to be, and when the numbers are those of the desk, each ring is round and each line straight, also where a frame hides a part of it.
 *
 *  - Rings of 8° in a row through the middle of all displays, 10° from each other, so some lie across any frame. One that is too wide there tells that the frame is wider than
 *    was told. All are of one size to the eye: if they grow towards the outer edges, the sides are turned by more than was told; if they shrink, the eye is
 *    nearer or the pictures are wider.
 *  - Lines along the row, above it and below, and leaning ones, which go on straight beyond a frame.
 *
 * As a tone it is shown by each display in place of the picture. */
final class MonitorChart(compiler: ShaderCompiler)(using VulkanDevice) extends Tone {
  val program: CoveringProgram = new CoveringProgram("monitor_chart", ToneGlsl.monitorChart, compiler)

  private val passes = new ShownPasses
  private var field: EyeField | Null = null

  override def prepare(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture, screens: ArraySeq[Screen]): Unit = {
    field = EyeField.of(viewpoint, before = field)
  }

  override def drawPart(list: VulkanCommandList, picture: HdrPicture, shown: VulkanImage, x: Int, y: Int, screen: Screen): Unit = {
    val ofEye = field
    if (ofEye == null) throw new IllegalStateException(s"${picture.label}: a chart of monitors is shown and not prepared")
    val displays = ofEye.screens
    val pass = passes.into(picture, shown, x, y, screen.signal)
    val onto = list.write(screen.data)
    list.render(pass)(render => program.draw(render)(MonitorChartPush(onto, list.write(displays.length)(i => displays(i)), displays.length, x, y, Pad())))
  }

  override def close(): Unit = program.close()
}


/** @param count of `displays` */
private[tone] final case class MonitorChartPush(onto: GpuAddress[ScreenData], displays: GpuAddress[EyeScreen], count: Int, x: Int, y: Int, pad: Pad[4]) derives GpuStruct
