package me.kright.prostor.examples.city

import imgui.ImGui
import imgui.`type`.ImString
import imgui.flag.{ImGuiCol, ImGuiCond, ImGuiKey, ImGuiSliderFlags, ImGuiWindowFlags}
import me.kright.prostor.engine.{AppPanel, AppQuality, ProstorApp}
import me.kright.prostor.engine.panel.MenuPad
import me.kright.prostor.osm.{Cities, OsmRegion, Place, Places}
import org.lwjgl.glfw.GLFW.{GLFW_KEY_F1, GLFW_KEY_F3, GLFW_KEY_TAB}

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import scala.collection.immutable.ArraySeq

/** Which city, from where, at what hour: Tab or Start opens it over the city, which goes on. F1 shows the keys. */
final class CityMenu(app: ProstorApp, program: CityProgram) {
  var isOpen = false
  var showsKeys = false
  private val navigation = new MenuPad(app.input.pad)
  private val text = new ImString(400)
  /** cities that begin as what is typed */
  private var suggested = ArraySeq.empty[String]
  // or the first letter waits until they are read
  app.work("the names of cities")(_ => Cities.all)
  private val kilometres = Array(2f)
  private val number = new Array[Float](1)
  if (app.inspecting != null) app.inspecting.panelsKey = GLFW_KEY_F3

  /** between `nextFrame` and `draw`, before the camera is turned */
  def draw(): Unit = {
    if (app.input.wasPressed(GLFW_KEY_TAB)) isOpen = !isOpen
    if (app.input.wasPressed(GLFW_KEY_F1)) showsKeys = !showsKeys
    isOpen = navigation.turn(isOpen)
    if (isOpen) {
      app.input.needsPointer = true
      val display = app.middleDisplay
      ImGui.setNextWindowPos(display.x + 0.985f * display.width, display.y + 0.03f * display.height, ImGuiCond.Always, 1f, 0f)
      ImGui.setNextWindowSize(Math.min(CityMenu.width * ImGui.getFontSize, 0.96f * display.width), 0f)
      if (ImGui.begin("city", CityMenu.still)) drawRows()
      ImGui.end()
    }
    if (showsKeys) drawKeys()
  }

  private def drawKeys(): Unit = {
    val display = app.middleDisplay
    ImGui.setNextWindowPos(display.x + 0.015f * display.width, display.y + 0.03f * display.height)
    if (ImGui.begin("keys", CityMenu.still | ImGuiWindowFlags.AlwaysAutoResize | ImGuiWindowFlags.NoInputs | ImGuiWindowFlags.NoFocusOnAppearing)) {
      for ((key, what) <- CityMenu.keys) {
        if (what.isEmpty) ImGui.separatorText(key) else {
          ImGui.textColored(1f, 0.8f, 0.42f, 1f, key)
          ImGui.sameLine(CityMenu.names * ImGui.getFontSize)
          ImGui.textUnformatted(what)
        }
      }
    }
    ImGui.end()
  }

  private def drawRows(): Unit = {
    drawPlaces()
    drawViews()
    drawSky()
    drawPicture()
    ImGui.newLine()
    ImGui.separator()
    ImGui.textDisabled(OsmRegion.attribution)
    ImGui.pushTextWrapPos(0f)
    ImGui.textDisabled(OsmRegion.attributionOfHeights)
    ImGui.popTextWrapPos()
  }

  private def drawPlaces(): Unit = {
    ImGui.alignTextToFramePadding()
    ImGui.textDisabled("city")
    ImGui.sameLine(CityMenu.names * ImGui.getFontSize)
    for (place <- Places.all) button(place.name.capitalize, f"${2 * place.halfX / 1000}%.0f x ${2 * place.halfZ / 1000}%.0f km")(program.open(place))

    row("other place")
    ImGui.setNextItemWidth(CityMenu.line * ImGui.getFontSize)
    // with the flag `EnterReturnsTrue` the text is there after Enter alone, and the button would read the one before
    if (ImGui.inputTextWithHint("###place", "a city, or 48.8583, 2.2945, or a link, or a box", text)) suggested = Place.suggest(text.get.nn)
    val isEntered = ImGui.isItemDeactivated && (ImGui.isKeyPressed(ImGuiKey.Enter) || ImGui.isKeyPressed(ImGuiKey.KeypadEnter))
    // not over the line that tells what was wrong
    if (!ImGui.isItemActive && program.word.isEmpty) hint("Type a city, or find the place on openstreetmap.org and paste the address of that page here (Ctrl+V), or type its latitude and longitude.")
    ImGui.sameLine()
    if (ImGui.button("open") || isEntered) openTyped()
    ImGui.sameLine()
    for (city <- suggested) {
      row("")
      if (ImGui.selectable(city, false, 0, CityMenu.line * ImGui.getFontSize, 0f)) {
        text.set(city)
        openTyped()
      }
      ImGui.sameLine()
    }
    row("its size")
    slider("size", kilometres(0), 0.5, Place.most / 1000, CityMenu.sizeOf(kilometres(0)), ImGuiSliderFlags.Logarithmic)(size => kilometres(0) = size.toFloat)
    hint("The first time, the map is downloaded: 2 km take 10 to 40 seconds. From 5 km on it is the map of a whole city or land, up to some hundred MB, and cutting it takes a minute or more. An island as a box: 32.2,34.5,34.7,35.75.")

    if (program.word.nonEmpty) {
      row("")
      if (!program.isOpening) ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.62f, 0.35f, 1f)
      ImGui.pushTextWrapPos(0f)
      ImGui.textUnformatted(program.word)
      ImGui.popTextWrapPos()
      if (!program.isOpening) ImGui.popStyleColor()
      ImGui.sameLine()
    }
    if (program.isOpening) {
      row("")
      button("cancel", "Stay in this city.")(program.giveUp())
    }
  }

  private def openTyped(): Unit = {
    suggested = ArraySeq.empty
    program.open(text.get.nn, kilometres(0) * 1000)
  }

  private def drawViews(): Unit = {
    val city = program.city
    if (city != null) {
      row("view")
      for (name <- CityViews.names if name != "tour" && (name != "river" || city.views.hasRiver)) button(name, "Fly there.")(city.camera.glideTo(city.views.named(name).nn))
      button("fly around", "It also starts by itself when you do nothing for a while.")(city.camera.beginTour())
      switch("walk", city.camera.isWalking, "Go down to the nearest street, or up again. Key: G")(city.camera.askedToWalk = true)
    }
  }

  private def drawSky(): Unit = {
    val sky = program.sky
    row("time")
    slider("hour", sky.hour, 0, 23.99, CityMenu.textOf(sky.hour))(hour => sky.hour = hour)
    for ((name, hour) <- CityMenu.hours) button(name, CityMenu.textOf(hour))(program.jumpTo(hour))
    row("clock")
    for ((name, pace) <- CityMenu.paces) {
      if (ImGui.radioButton(name, sky.clock.pace == pace)) sky.clock.pace = pace
      ImGui.sameLine()
    }
    row("date")
    // who lets the days go comes into the next year
    val today = Math.floorMod(sky.day - 1, 365) + 1
    slider("day", today, 1, 365, CityMenu.dateOf(today))(day => sky.day = day.round.toInt)
    row("clouds")
    slider("clouds", sky.cover, 0, 1, s"${Math.round(sky.cover * 100)} %")(cover => sky.cover = cover)
    row("visibility")
    slider("haze", sky.visibility / 1000, 3, 150, f"${sky.visibility / 1000}%.0f km", ImGuiSliderFlags.Logarithmic)(far => sky.visibility = far * 1000)
  }

  private def drawPicture(): Unit = {
    row("quality")
    for (quality <- AppQuality.values) {
      val settings = app.limits.nearest(quality.of(app.settings))
      if (ImGui.radioButton(CityMenu.nameOf(quality), settings == app.settings)) app.settings = settings
      ImGui.sameLine()
    }
    row("show")
    switch("traffic", program.hasTraffic, "Moving cars, trams, boats and people.")(program.hasTraffic = !program.hasTraffic)
    switch("reflections", program.hasMirror, "Houses and bridges reflected in the water.")(program.hasMirror = !program.hasMirror)
    switch("keys", showsKeys, "Key: F1") { showsKeys = !showsKeys }
    switch("frame rate", program.showsPace, "Frames a second, and how long one takes.")(program.showsPace = !program.showsPace)
    val inspector = app.inspecting
    if (inspector != null) {
      row("engine")
      for ((panel, name) <- CityMenu.panels) switch(name, inspector.shows(panel), "A panel for developers.")(inspector.show(panel, !inspector.shows(panel)))
    }
    row("")
    button("close", "Key: Tab") { isOpen = false }
  }

  /** the value stands beside it, where the handle does not cover it */
  private def slider(name: String, value: Double, from: Double, to: Double, shown: String, flags: Int = 0)(ask: Double => Unit): Unit = {
    number(0) = value.toFloat
    ImGui.setNextItemWidth(CityMenu.slider * ImGui.getFontSize)
    if (ImGui.sliderFloat(s"###$name", number, from.toFloat, to.toFloat, "", flags)) ask(Math.clamp(number(0).toDouble, from, to))
    ImGui.sameLine()
    ImGui.textUnformatted(shown)
    ImGui.sameLine((CityMenu.names + CityMenu.slider + CityMenu.value) * ImGui.getFontSize)
  }

  private def row(name: String): Unit = {
    ImGui.newLine()
    ImGui.alignTextToFramePadding()
    ImGui.textDisabled(name)
    ImGui.sameLine(CityMenu.names * ImGui.getFontSize)
  }

  private def button(name: String, about: String)(click: => Unit): Unit = {
    if (ImGui.button(name)) click
    hint(about)
    ImGui.sameLine()
  }

  private def switch(name: String, isOn: Boolean, about: String)(click: => Unit): Unit = {
    if (ImGui.checkbox(name, isOn)) click
    hint(about)
    ImGui.sameLine()
  }

  /** of what was drawn last, in lines that are not long */
  private def hint(about: String): Unit = if (ImGui.beginItemTooltip()) {
    ImGui.pushTextWrapPos(CityMenu.hint * ImGui.getFontSize)
    ImGui.textUnformatted(about)
    ImGui.popTextWrapPos()
    ImGui.endTooltip()
  }
}


private object CityMenu {
  private val still = ImGuiWindowFlags.NoTitleBar | ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoSavedSettings
  /** in heights of a letter: all of it, the names of rows, a line to type in, a slider, its value, a hint */
  private inline val width = 46f
  private inline val names = 7f
  private inline val line = 32f
  private inline val slider = 16f
  private inline val value = 5f
  private inline val hint = 24f
  private val hours = ArraySeq("morning" -> 6.6, "noon" -> 12.0, "evening" -> 17.6, "night" -> 22.5)
  private val paces = ArraySeq("stopped" -> 0.0, "real time" -> 1.0, "a day in 10 minutes" -> 144.0)
  private val panels = ArraySeq(AppPanel.Settings -> "graphics", AppPanel.Times -> "timing", AppPanel.Memory -> "memory")
  /** a key without words is a heading */
  private val keys = ArraySeq(
    "Tab" -> "menu", "F1" -> "show or hide this list",
    "mouse" -> "", "left" -> "drag the ground", "right" -> "turn the view", "wheel" -> "fly closer or away",
    "keyboard" -> "", "W A S D" -> "fly", "Q E" -> "down, up", "Shift" -> "faster", "G" -> "walk, or fly again",
    "gamepad" -> "", "sticks" -> "fly and turn", "triggers" -> "down, up", "RB" -> "faster", "Y" -> "walk, or fly again", "Start" -> "menu")
  private val date = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)

  private def textOf(hour: Double): String = {
    val minutes = (hour * 60).toInt
    f"${minutes / 60}%02d:${minutes % 60}%02d"
  }

  private def dateOf(day: Int): String = LocalDate.ofYearDay(2026, day).format(date)

  private def sizeOf(kilometres: Double): String = if (kilometres < 10) f"$kilometres%.1f km" else f"$kilometres%.0f km"

  private def nameOf(quality: AppQuality): String = quality match {
    case AppQuality.Light => "low"
    case AppQuality.Usual => "medium"
    case AppQuality.Finest => "high"
  }
}
