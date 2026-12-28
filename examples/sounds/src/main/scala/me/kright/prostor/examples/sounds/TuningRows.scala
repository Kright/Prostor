package me.kright.prostor.examples.sounds

import imgui.ImGui
import me.kright.prostor.voices.{SoundNumber, SoundNumbers}

/** The numbers of a sound to be dragged by ear while it plays, in trees by their names, and two buttons by which all of them go out as text and come in. */
final class TuningRows {
  private val dragged = new Array[Double](1)
  private var problem = ""

  /** @return the same, or what has been made of it */
  def draw[T: SoundNumbers](sound: T): T = {
    var now = sound
    if (ImGui.button("copy all numbers")) ImGui.setClipboardText(sound.text)
    ImGui.sameLine()
    if (ImGui.button("take them from the clipboard")) {
      val text = ImGui.getClipboardText
      if (text != null) now = changed(now)(_.changedBy(text))
    }
    if (problem.nonEmpty) ImGui.textDisabled(problem)
    drawBranch(sound.numbers.toArray, prefix = "") { number => now = changed(now)(_.withNumber(number.name, number.value)) }
    now
  }

  private def changed[T](sound: T)(change: T => T): T =
    try {
      val made = change(sound)
      problem = ""
      made
    } catch { case e: IllegalArgumentException =>
      problem = e.getMessage.nn.take(150)
      sound
    }

  private def drawBranch(numbers: Array[SoundNumber], prefix: String)(tell: SoundNumber => Unit): Unit = {
    var i = 0
    while (i < numbers.length) {
      val name = numbers(i).name.drop(prefix.length)
      val dot = name.indexOf('.')
      if (dot < 0) {
        drawNumber(numbers(i), name, tell)
        i += 1
      } else {
        val branch = prefix + name.take(dot + 1)
        val inside = numbers.drop(i).takeWhile(_.name.startsWith(branch))
        if (ImGui.treeNode(name.take(dot))) {
          drawBranch(inside, branch)(tell)
          ImGui.treePop()
        }
        i += inside.length
      }
    }
  }

  private def drawNumber(number: SoundNumber, shown: String, tell: SoundNumber => Unit): Unit = {
    dragged(0) = number.value
    ImGui.setNextItemWidth(8f * ImGui.getFontSize)
    if (ImGui.dragScalar(s"$shown###${number.name}", dragged, TuningRows.step(number.value).toFloat, 0.0, 0.0, "%.4g")) tell(SoundNumber(number.name, dragged(0)))
  }
}


private object TuningRows {
  /** for a pixel: half a percent, and from 0 a step that leads away from it */
  def step(value: Double): Double = {
    val share = 0.005 * Math.abs(value)
    if (value == 0) 0.01 else if (Math.abs(value) < 0.01) share else Math.max(0.002, share)
  }
}
