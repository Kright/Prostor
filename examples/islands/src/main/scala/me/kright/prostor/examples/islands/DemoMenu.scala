package me.kright.prostor.examples.islands

import imgui.ImGui
import imgui.flag.{ImGuiCond, ImGuiSliderFlags, ImGuiWindowFlags}
import me.kright.prostor.engine.{AppInspector, AppPanel, ProstorApp}
import me.kright.prostor.engine.panel.MenuPad
import me.kright.prostor.examples.sounds.SoundRows
import me.kright.prostor.sky.EarthSky
import org.lwjgl.glfw.GLFW.{GLFW_KEY_M, GLFW_KEY_TAB}

import scala.collection.immutable.ArraySeq

/** All that there is to see and to try, by a click or the cross of a gamepad: Tab or Start opens it over the flight, which goes on. */
final class DemoMenu(app: ProstorApp, game: IslandsGame, sky: EarthSky) {
  var isOpen = false
  private val navigation = new MenuPad(app.input.pad)
  private val rowsOfSound = if (game.sound == null) null else new SoundRows(game.sound, PlaneSound.buses)
  private val visibility = Array(IslandsGame.visibility.toFloat / 1000)
  private val thickness = new Array[Float](1)

  /** between `nextFrame` and `draw`, before the camera is turned: the mouse is let go while the menu is open */
  def draw(): Unit = {
    val wasOpen = isOpen
    if (app.input.wasPressed(GLFW_KEY_TAB)) isOpen = !isOpen
    isOpen = navigation.turn(isOpen)
    val inspector = app.inspecting
    if (inspector != null) {
      if (app.input.wasPressed(GLFW_KEY_M)) turnScreen(inspector)
      // both have the same place
      if (isOpen && !wasOpen) inspector.show(AppPanel.Monitors, isShown = false)
    }
    if (isOpen) {
      app.input.needsPointer = true
      // beside the list of keys, under what the race tells
      val display = app.middleDisplay
      ImGui.setNextWindowPos(display.x + 0.98f * display.width, display.y + 0.12f * display.height, ImGuiCond.Always, 1f, 0f)
      ImGui.setNextWindowSize(Math.min(DemoMenu.width * ImGui.getFontSize, 0.96f * display.width), 0f)
      if (ImGui.begin("demo", ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoSavedSettings)) drawRows()
      ImGui.end()
    }
  }

  private def turnScreen(inspector: AppInspector): Unit = {
    inspector.show(AppPanel.Monitors, !inspector.shows(AppPanel.Monitors))
    if (inspector.shows(AppPanel.Monitors)) isOpen = false
  }

  private def drawRows(): Unit = {
    ImGui.textUnformatted("Everything here is made by the engine while you look: go somewhere, open a panel, change it.")
    ImGui.sameLine()
    val inspector = app.inspecting
    if (inspector != null) {
      row("screen")
      button("field of view, one monitor or three, their size, angles and frames, your eyes", "M; F11 goes from a window to full screen and to three monitors")(turnScreen(inspector))
    }
    row("go to")
    for (sight <- Sight.values) button(sight.title, "another hour and place, from which the plane flies on")(game.go(sight))

    val comparisons = game.comparisons
    val sight = game.sight
    row("here")
    ImGui.textWrapped(if (sight == null) DemoMenu.wordsOfRace else sight.words)
    ImGui.sameLine()
    if (sight == null) ArraySeq(comparisons.shadows, comparisons.clouds, comparisons.edges).foreach(compare) else sight.compared(comparisons).foreach(compare)
    drawReflections()
    if (comparisons.offersHdr) compare(comparisons.display)
    drawHaze()

    if (inspector != null) {
      row("engine")
      panel(inspector, AppPanel.Sky, "sky and hour", "the hour, the day, the place, the moon, the clouds")
      panel(inspector, AppPanel.Settings, "graphics", "MSAA, shadows, ray tracing, bloom, exposure, vertical sync, and what they cost")
      panel(inspector, AppPanel.Times, "times", "what each pass of the frame takes, on both processors")
      panel(inspector, AppPanel.Memory, "memory", "what lies on the card and whose it is")
      panel(inspector, AppPanel.Scene, "scene", "how many things there are, and how many are drawn")
      panel(inspector, AppPanel.Graph, "frame graph", "all passes with the images they read and leave (F2)")
    }

    if (rowsOfSound != null) {
      ImGui.newLine()
      rowsOfSound.draw(DemoMenu.names)
      ImGui.sameLine()
    }

    row("flight")
    switch("pause", game.time.isPaused, "P")(game.time.isPaused = !game.time.isPaused)
    switch("free camera", game.camera.isFree, "C: W A S D fly it, the right button turns it while a panel is open")(game.camera.switch())
    switch("its lamps", game.areLampsOn, "L")(game.areLampsOn = !game.areLampsOn)
    switch("its smoke", game.trail.isOn, "T")(game.trail.isOn = !game.trail.isOn)
    drawThickness()
    switch("keys", game.keys.isShown, "F1")(game.keys.isShown = !game.keys.isShown)
    button("begin anew", "R")(game.beginAnew())
    if (sky.clock.nn.isByHand) button("the evening again", "the hour of the start, and it goes on")(game.giveBackEvening())
    button("close", "Tab"){ isOpen = false }
  }

  private def compare(comparison: Comparison): Unit = {
    row(comparison.name)
    ImGui.setItemTooltip(comparison.hint)
    val chosen = comparison.chosen()
    for (way <- comparison.ways.indices) {
      val time = comparison.times(way)
      val label = if (time.isNaN) comparison.ways(way) else f"${comparison.ways(way)}%s, $time%.2f ms"
      if (ImGui.radioButton(s"$label###${comparison.name}$way", chosen == way)) comparison.choose(way)
      ImGui.setItemTooltip("ms the card takes for the whole frame; pause to compare them for the very same picture")
      // for the time not to move what is beside it
      ImGui.sameLine((DemoMenu.names + DemoMenu.ways * (way + 1)) * ImGui.getFontSize)
    }
  }

  private def drawReflections(): Unit = {
    val refusal = game.comparisons.raysRefusal
    if (refusal == null) compare(game.comparisons.reflections)
    else {
      row("ray tracing")
      ImGui.textDisabled(s"not here: $refusal")
      ImGui.sameLine()
    }
  }

  private def drawHaze(): Unit = {
    row("haze")
    ImGui.setNextItemWidth(2 * DemoMenu.ways * ImGui.getFontSize)
    if (ImGui.sliderFloat("###haze", visibility, 2, 200, "one sees %.0f km by the sea", ImGuiSliderFlags.Logarithmic)) {
      sky.planet = IslandsGame.air(Math.clamp(visibility(0).toDouble, 2.0, 200.0) * 1000)
    }
    ImGui.sameLine()
  }

  private def drawThickness(): Unit = {
    thickness(0) = game.trail.thickness.toFloat
    ImGui.setNextItemWidth(DemoMenu.ways * ImGui.getFontSize)
    if (ImGui.sliderFloat("###thickness", thickness, PlaneTrail.faint.toFloat, PlaneTrail.ofAirShow.toFloat, "%.2f m² a metre", ImGuiSliderFlags.Logarithmic)) {
      game.trail.thickness = Math.clamp(thickness(0).toDouble, PlaneTrail.faint, PlaneTrail.ofAirShow)
    }
    ImGui.setItemTooltip("how thick its smoke is: from faint, through which the land is seen, to that of an air show")
    ImGui.sameLine()
  }

  private def row(name: String): Unit = {
    ImGui.newLine()
    ImGui.alignTextToFramePadding()
    ImGui.textDisabled(name)
    ImGui.sameLine(DemoMenu.names * ImGui.getFontSize)
  }

  private def panel(inspector: AppInspector, which: AppPanel, name: String, hint: String): Unit =
    switch(name, inspector.shows(which), hint)(inspector.show(which, !inspector.shows(which)))

  private def button(name: String, hint: String)(click: => Unit): Unit = {
    if (ImGui.button(name)) click
    ImGui.setItemTooltip(hint)
    ImGui.sameLine()
  }

  private def switch(name: String, isOn: Boolean, hint: String)(click: => Unit): Unit = {
    if (ImGui.checkbox(name, isOn)) click
    ImGui.setItemTooltip(hint)
    ImGui.sameLine()
  }
}


private object DemoMenu {
  /** in heights of a letter: all of it, the names of rows, one way of a comparison */
  private inline val width = 75f
  private inline val names = 8f
  private inline val ways = 12f
  private val wordsOfRace = "An evening over the islands: the sun sets while ten rings are flown through, or not, and villages light their lamps."
}
