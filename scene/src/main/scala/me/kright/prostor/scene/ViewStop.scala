package me.kright.prostor.scene

import me.kright.prostor.view.LineColor
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** A colour of a number, 0 to 1 as sRGB encodes it.
 *
 * @param text of the number, for a legend
 * @param at   what the shader writes for it */
final case class ViewStop(text: String, at: Double, red: Double, green: Double, blue: Double) derives CanEqual {
  def color: LineColor = LineColor(red, green, blue)
}


private[scene] object ViewStop {
  type Color = (red: Double, green: Double, blue: Double)
  val black: Color = (0.0, 0.0, 0.0)
  /** what is there and has nothing */
  val dark: Color = (0.2, 0.2, 0.2)
  val blue: Color = (0.15, 0.35, 1.0)
  val cyan: Color = (0.1, 0.8, 0.9)
  val green: Color = (0.15, 0.8, 0.2)
  val yellow: Color = (1.0, 0.85, 0.1)
  val red: Color = (1.0, 0.15, 0.1)

  /** @param numbers in the order of their places
   *  @param place   of a number on the scale */
  def scale(numbers: (Color, Int)*)(place: Double => Double): ArraySeq[ViewStop] =
    ArraySeq.from(for ((color, number) <- numbers) yield ViewStop(number.toString, place(number), color.red, color.green, color.blue))

  val timesOver: ArraySeq[ViewStop] = scale(black -> 0, blue -> 1, green -> 2, yellow -> 4, red -> 8)(identity)
}


private[scene] final case class GpuViewStop(red: Float, green: Float, blue: Float, at: Float) derives GpuStruct


private[scene] object GpuViewStop {
  def apply(stop: ViewStop): GpuViewStop = GpuViewStop(stop.red.toFloat, stop.green.toFloat, stop.blue.toFloat, stop.at.toFloat)
}
