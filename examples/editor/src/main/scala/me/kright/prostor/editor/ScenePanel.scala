package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.ImGuiTreeNodeFlags
import me.kright.prostor.scene.CountText
import me.kright.prostor.scenefile.{Layout, LayoutModel, LayoutThing}

import scala.collection.immutable.ArraySeq

/** The panel N of a scene: what is chosen, in numbers that may be changed, its model, and the models that cannot be read. */
private[editor] final class ScenePanel(scene: EditedScene, chosen: ChosenThings, states: ThingStates, side: SidePanel) {
  var isOpen = true
  private val fields = new PanelNumbers(scene)
  private val lamps = new LampNumbers(fields)
  private[editor] val numbers = new ThingNumbers(scene, chosen, fields, lamps)
  private val sheet = new ModelSheet

  /** between `nextFrame` and `draw`
   *
   * @return its width in pixels, 0 if it is shut */
  def draw(): Double = if (!isOpen) 0 else side.draw {
    val file = scene.file
    if (file == null) ImGui.textUnformatted("a new scene, Ctrl+S gives it a name") else SidePanel.name(file)
    ImGui.textDisabled(s"${CountText.of(layout.things.size, "thing")} of ${CountText.of(layout.models.size, "model")}${if (scene.hasChanges) ", not saved" else ""}")
    for ((model, why) <- scene.broken) SidePanel.warn(s"$model: ${why.getMessage}")

    val name = chosen.active
    if (name == null) ImGui.textDisabled("nothing is chosen")
    else {
      val thing = layout.thing(name)
      ImGui.separatorText(if (chosen.names.size == 1) name else s"$name, the last of ${chosen.names.size}")
      fields.drawAll {
        numbers.draw(thing)
        drawRest(thing)
      }
    }
  }

  private def drawLampsOf(model: LayoutModel): Unit =
    if (model.lamps.nonEmpty && ImGui.collapsingHeader(s"${CountText.of(model.lamps.size, "lamp")} of the model ${model.name}###lamps", ImGuiTreeNodeFlags.DefaultOpen)) {
      ImGui.textWrapped(s"A change is for all things of this model, ${layout.things.valuesIterator.count(thing => model.name.equals(thing.model))} of them.")
      for ((lamp, i) <- model.lamps.zipWithIndex) {
        val node = lamp.node
        if (model.lamps.size > 1) ImGui.separatorText(if (node == null) s"lamp ${i + 1}" else node)
        ImGui.pushID(i)
        lamps.draw(lamp, ArraySeq(lamp), s"the lamp of the model ${model.name}") { change =>
          val before = scene.layout.model(model.name)
          scene.layout.withModel(before.copy(lamps = before.lamps.updated(i, change(before.lamps(i)))))
        }
        ImGui.popID()
      }
    }

  private def layout: Layout = scene.standing.layout

  private def drawRest(thing: LayoutThing): Unit = {
    val (group, own, model) = (thing.group, thing.own, thing.model)
    if (group == null) ImGui.textDisabled("of no group") else ImGui.textUnformatted(s"group $group")
    if (own != null) ImGui.textWrapped(s"of the game: ${own.text}")
    if (states.isLocked(thing.name)) ImGui.textDisabled("locked")
    if (thing.isPlace) ImGui.textDisabled("a place without a model")
    else if (model != null) {
      drawLampsOf(layout.model(model))
      val shown = scene.standing.model(model)
      if (shown == null) ImGui.textDisabled(s"the model $model is not there yet")
      else if (ImGui.collapsingHeader(s"the model $model###model")) sheet.draw(shown)
    }
  }
}
