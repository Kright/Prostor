package me.kright.prostor.editor

import me.kright.prostor.view.LineColor

/** of lines over a thing: as Blender has them for what is chosen, white for all else */
private object ChoiceColors {
  private val active = LineColor(1, 0.63, 0.16)
  private val other = LineColor(0.93, 0.34, 0)

  def of(chosen: ChosenThings, name: String): LineColor =
    if (chosen.isActive(name)) active else if (chosen.contains(name)) other else LineColor.white
}
