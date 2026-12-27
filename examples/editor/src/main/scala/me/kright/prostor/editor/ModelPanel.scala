package me.kright.prostor.editor

import imgui.ImGui

/** The panel N of a model that is looked at: why its file cannot be read, the hour, and what there is to know of it. */
private[editor] final class ModelPanel(looked: LookedModel, light: ModelLight, side: SidePanel) {
  var isOpen = true
  private val hour = new Array[Float](1)
  private val sheet = new ModelSheet

  /** between `nextFrame` and `draw`
   *
   * @return its width in pixels, 0 if it is shut */
  def draw(): Double = if (!isOpen) 0 else side.draw {
    SidePanel.name(looked.file)
    drawState()
    ImGui.separatorText("light")
    drawHour()
    val model = looked.model
    if (model != null) sheet.draw(model)
  }

  private def drawState(): Unit = {
    val why = looked.failure
    if (why != null) SidePanel.warn(why)
    else if (looked.isReading) ImGui.textDisabled(if (looked.model == null) "it is read" else "it was written, and is read again")
  }

  /** the field alone, for a menu too */
  def drawHour(): Unit = {
    hour(0) = light.hour.toFloat
    if (ImGui.sliderFloat("hour", hour, ModelLight.earliest, ModelLight.latest, light.hourText)) light.hour = hour(0)
  }
}
