package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.ImGuiColorEditFlags
import me.kright.gametools.mathutil.SrgbCurve
import me.kright.prostor.engine.layout.StandingLayout
import me.kright.prostor.light.LampColor
import me.kright.prostor.model.LinearColor
import me.kright.prostor.scenefile.{Layout, LayoutLamp}

import java.util.Locale
import scala.collection.immutable.ArraySeq

/** How strong a lamp is, its colour, its cone and how far it reaches, in fields of a panel: of a thing, of several, or of a model. */
private[editor] final class LampNumbers(numbers: PanelNumbers) {
  private val kelvin = new Array[Double](1)
  private val painted = new Array[Float](3)

  /** @param all    that a number is given to, `lamp` among them
   *  @param whose  for the names of steps
   *  @param change the scene in which all of them are changed */
  def draw(lamp: LayoutLamp, all: ArraySeq[LayoutLamp], whose: String)(change: (LayoutLamp => LayoutLamp) => Layout): Unit = {
    def isMixed(of: LayoutLamp => Double): Boolean = all.exists(of(_) != of(lamp))

    val shown = StandingLayout.lampOf(lamp)
    numbers.number("strength", lamp.candela, speed = Math.max(0.05, lamp.candela * 0.005), if (lamp.candela < 10) "%.1f cd" else "%.0f cd", whose, isMixed(_.candela)) { candela =>
      change(_.copy(candela = Math.max(0, PanelNumbers.rounded(candela, 10))))
    }
    ImGui.textDisabled(s"${LampNumbers.text("%.3g", shown.luxAt(LampMarks.edge))} lx on what is ${LampMarks.edge.toInt} m away. In candela: a candle 1,\na bulb 60 to 100, a street lantern 1000 to 5000,\na headlight 30 000")
    drawColor(lamp, shown.color, all, whose)(change)
    drawCone(lamp, whose, isMixed)(change)

    val isWhole = lamp.reach == null
    numbers.number("reach", shown.reach, speed = 0.05, "%.1f m", whose, isMixed(StandingLayout.lampOf(_).reach))(reach => change(_.copy(reach = Math.max(0, PanelNumbers.rounded(reach, 100)))))
    ImGui.setItemTooltip("where its light has come to nothing: a short one is cheaper where lamps are many")
    if (ImGui.checkbox("as far as it gives 1 lx", isWhole)) numbers.put(s"reach of $whose", change(_.copy(reach = if (isWhole) PanelNumbers.rounded(shown.reach, 100) else null)))
  }

  private def drawColor(lamp: LayoutLamp, light: LampColor, all: ArraySeq[LayoutLamp], whose: String)(change: (LayoutLamp => LayoutLamp) => Layout): Unit = {
    val (itsColor, itsKelvin) = (lamp.color, lamp.kelvin)
    val isMixed = all.exists(StandingLayout.lampOf(_).color != light)
    val pure = LampNumbers.pure(light)
    if (ImGui.radioButton("warmth", itsColor == null) && itsColor != null) numbers.put(s"warmth of $whose", change(_.copy(kelvin = LampNumbers.bulb, color = null)))
    ImGui.sameLine()
    if (ImGui.radioButton("colour", itsColor != null) && itsColor == null) numbers.put(s"colour of $whose", change(_.copy(kelvin = null, color = pure)))
    painted(0) = SrgbCurve.fromLinear(pure.r).toFloat
    painted(1) = SrgbCurve.fromLinear(pure.g).toFloat
    painted(2) = SrgbCurve.fromLinear(pure.b).toFloat
    if (itsColor == null) {
      kelvin(0) = if (itsKelvin == null) LayoutLamp.usualKelvin else itsKelvin
      val isTurned = ImGui.sliderScalar("##warmth", kelvin, LampNumbers.leastShown, LampNumbers.mostShown, if (isMixed) "%.0f K, mixed" else "%.0f K")
      val next = Math.clamp(PanelNumbers.rounded(kelvin(0), 0.1), LayoutLamp.leastKelvin, LayoutLamp.mostKelvin)
      numbers.follow(s"warmth of $whose", isTurned)(change(_.copy(kelvin = next, color = null)))
      ImGui.setItemTooltip("a candle 1900, a bulb 2700, a white LED 4000 to 6500")
      ImGui.sameLine()
      ImGui.colorButton("its light", painted(0), painted(1), painted(2), 1f, ImGuiColorEditFlags.NoTooltip)
    } else {
      val isPainted = ImGui.colorEdit3(if (isMixed) "mixed###painted" else "###painted", painted, ImGuiColorEditFlags.PickerHueWheel)
      val next = LinearColor(LampNumbers.lightOf(painted(0)), LampNumbers.lightOf(painted(1)), LampNumbers.lightOf(painted(2)))
      // black is no colour of a light
      numbers.follow(s"colour of $whose", isPainted && next.r + next.g + next.b > 0)(change(_.copy(kelvin = null, color = next)))
      ImGui.setItemTooltip("how bright it is does not matter: that is the strength")
    }
  }

  private def drawCone(lamp: LayoutLamp, whose: String, isMixed: (LayoutLamp => Double) => Boolean)(change: (LayoutLamp => LayoutLamp) => Layout): Unit = {
    val outer = lamp.outer
    if (ImGui.checkbox("a cone", outer != null)) numbers.put(s"cone of $whose", change(if (outer == null) _.opened(LampNumbers.usualOuter) else _.copy(inner = 0, outer = null)))
    if (outer != null) {
      numbers.number("cone", LampNumbers.wholeOf(outer), speed = 0.4, "%.1f°", whose, isMixed(LampNumbers.outerOf))(degrees => change(_.opened(LampNumbers.halfOf(degrees))))
      ImGui.setItemTooltip("from edge to edge, as Spot Size in Blender. In the file `outer` is half of it, in radians from the axis")
      numbers.number("full light within", LampNumbers.wholeOf(lamp.inner), speed = 0.4, "%.1f°", whose, isMixed(_.inner))(degrees => change(_.falling(LampNumbers.halfOf(degrees))))
      ImGui.setItemTooltip("across too: out of it the light falls to the edge. 0 is the softest, near the cone the sharpest. In the file `inner` is half of it, in radians from the axis")
    }
  }
}


private object LampNumbers {
  private inline val bulb = 2700.0
  /** radians */
  private inline val usualOuter = Math.PI / 4
  /** of the slider: beyond them nothing is seen to change, and a number may be typed */
  private inline val leastShown = 1700.0
  private inline val mostShown = 10_000.0

  /** degrees from edge to edge
   *
   * @param half radians from the axis, as a [[LayoutLamp]] has them */
  private def wholeOf(half: Double): Double = 2 * Math.toDegrees(half)

  private def halfOf(whole: Double): Double = Math.toRadians(whole) / 2

  private def outerOf(lamp: LayoutLamp): Double = {
    val outer = lamp.outer
    if (outer == null) Math.PI else outer
  }

  /** the greatest number is 1 */
  private def pure(light: LampColor): LinearColor = {
    val most = Math.max(light.r, Math.max(light.g, light.b))
    LinearColor(PanelNumbers.rounded(light.r / most, 1e4), PanelNumbers.rounded(light.g / most, 1e4), PanelNumbers.rounded(light.b / most, 1e4))
  }

  private def lightOf(srgb: Float): Double = PanelNumbers.rounded(SrgbCurve.toLinear(srgb), 1e4)

  private def text(format: String, value: Double): String = format.formatLocal(Locale.ROOT, value)
}
