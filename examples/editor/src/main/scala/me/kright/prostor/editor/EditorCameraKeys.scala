package me.kright.prostor.editor

import me.kright.prostor.engine.camera.{OrbitCamera, OrbitSide}

import scala.collection.immutable.ArraySeq

/** What `OrbitCamera` and `OrbitAxes` read by themselves, and what of it a menu does too. */
private object EditorCameraKeys {
  def parts(camera: EditorCamera, desk: EditorDesk): ArraySeq[MenuPart] = {
    val orbit = camera.orbit
    ArraySeq(
      MenuPart(EditorMenu.View)(
        EditorCommand.ofBrick("To what is chosen", "numpad .")(camera.glideTo(desk.chosenBox.nn)).unless(if (desk.chosenBox == null) "nothing is chosen" else null),
        EditorCommand.ofBrick("To all", "Home")(camera.glideTo(desk.box.nn)).unless(if (desk.box == null) "there is nothing yet" else null),
        EditorCommand.ofBrick("Without perspective", "numpad 5") { orbit.isOrthographic = !orbit.isOrthographic }.ticked(orbit.isOrthographic),
        EditorCommand.ofBrick("Fly", "Shift+`")(orbit.beginFlight()),
        new EngineKeys("middle button", "goes round"),
        new EngineKeys("Shift+middle button", "aside"),
        new EngineKeys("wheel, Ctrl+middle button", "nearer and farther"),
        new EngineKeys("numpad +, -", "nearer, farther"),
        new EngineKeys("numpad 2, 4, 6, 8", "round by 15°; with Ctrl aside"),
        new EngineKeys("the axes at the top right", "a click on a ball looks from there, once more from the other side; a drag goes round, the buttons under it nearer, aside, and perspective")),
      MenuPart(EditorMenu.View, "From")(
        from(orbit, OrbitSide.Front, "the front"),
        from(orbit, OrbitSide.Back, "the back"),
        from(orbit, OrbitSide.Right, "the right"),
        from(orbit, OrbitSide.Left, "the left"),
        from(orbit, OrbitSide.Top, "the top"),
        from(orbit, OrbitSide.Bottom, "below"),
        new EngineKeys("numpad 9", "from the opposite side")))
  }

  private def from(orbit: OrbitCamera, side: OrbitSide, name: String): EditorCommand =
    EditorCommand.ofBrick(s"From $name", side.key.replaceFirst("(?=.$)", "numpad ").nn)(orbit.look(side))
}
