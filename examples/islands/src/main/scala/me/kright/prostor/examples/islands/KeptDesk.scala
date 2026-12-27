package me.kright.prostor.examples.islands

import imgui.ImGui
import me.kright.prostor.engine.{ProstorApp, SettingsFile}

/** Keeps what the player has told of the screen: the field of view, the monitors, how far the window goes over them. What is tried in the menu, shadows or clouds, ends with the flight. */
final class KeptDesk(app: ProstorApp, file: SettingsFile) {
  tell()

  /** once a turn, between `nextFrame` and `draw` */
  def keep(): Unit = {
    val (now, saved) = (app.settings, file.saved)
    // not at each step of a slider that is dragged
    if ((now.rigs != saved.rigs || now.spread != saved.spread) && !ImGui.isMouseDown(0)) {
      file.save(saved.copy(rigs = now.rigs, spread = now.spread))
      tell()
    }
  }

  private def tell(): Unit = {
    val refusal = file.refusal
    if (refusal != null) app.tell(refusal)
  }
}
