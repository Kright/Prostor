package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.ImGuiSliderFlags
import me.kright.prostor.scenefile.LayoutSky
import me.kright.prostor.sky.Heavens

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The hour, the day of the year and the latitude of a scene, to be dragged: each time is one step of undo. */
private[editor] final class SkyFields(scene: EditedScene) {
  private val hour, latitude = new Array[Float](1)
  private val day = new Array[Int](1)
  private val numbers = new PanelNumbers(scene)
  private var isDrawn = false

  /** of the scene now, also while one is dragged */
  private def sky: LayoutSky = EditedScene.skyOf(scene.standing.layout)

  /** within a menu */
  def draw(): Unit = {
    isDrawn = true
    numbers.drawAll(drawFields(sky))
  }

  /** once a frame, after the menus */
  def follow(): Unit = {
    // a click beside the menu shuts it under a number that is typed
    if (!isDrawn) numbers.settle()
    isDrawn = false
  }

  private def drawFields(now: LayoutSky): Unit = {
    ImGui.pushItemWidth(SkyFields.width * ImGui.getFontSize)
    hour(0) = now.hour.toFloat
    val isHour = ImGui.sliderFloat("hour", hour, 0f, 24f, SkyFields.hourText(now.hour), ImGuiSliderFlags.AlwaysClamp)
    follow("hour", isHour)(_.copy(hour = SkyFields.rounded(hour(0))))
    day(0) = now.day
    val isDay = ImGui.sliderInt("day", day, 1, 365, SkyFields.dayText(now.day), ImGuiSliderFlags.AlwaysClamp)
    follow("day", isDay)(_.copy(day = day(0)))
    latitude(0) = Math.toDegrees(now.latitude).toFloat
    val isLatitude = ImGui.sliderFloat("latitude", latitude, -90f, 90f, SkyFields.latitudeText(now.latitude), ImGuiSliderFlags.AlwaysClamp)
    follow("latitude", isLatitude)(_.copy(latitude = Math.clamp(Math.rint(Math.toRadians(latitude(0)) * 1e4) / 1e4, -Math.PI / 2, Math.PI / 2)))
    ImGui.popItemWidth()
    ImGui.textDisabled(SkyFields.sunText(now))
  }

  private def follow(name: String, isChanged: Boolean)(change: LayoutSky => LayoutSky): Unit =
    numbers.follow(s"the $name of the sky", isChanged)(scene.layout.withSky(change(EditedScene.skyOf(scene.layout))))
}


private[editor] object SkyFields {
  /** in heights of a letter */
  private inline val width = 18f
  /** degrees: under it the sun lights nothing of the sky, and the faintest stars come out */
  private inline val night = -18.0
  private val dayFormat = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH).nn

  /** as the file has an hour */
  def rounded(hour: Double): Double = Math.rint(hour * 100) / 100

  /** 9:30 */
  def hourText(hour: Double): String = {
    val minutes = Math.round(hour * 60).toInt
    f"${minutes / 60}:${minutes % 60}%02d"
  }

  private def dayText(day: Int): String = LocalDate.ofYearDay(2026, Math.min(day, 365)).nn.format(dayFormat).nn

  private def latitudeText(radians: Double): String = "%.1f° %s".formatLocal(Locale.ROOT, Math.abs(Math.toDegrees(radians)), if (radians < 0) "south" else "north")

  private def sunText(sky: LayoutSky): String = {
    val high = Math.toDegrees(Math.asin(Heavens.over(sky.latitude, sky.day, sky.hour).sun.y))
    if (high >= 0) s"the sun is ${Math.round(high)}° high"
    else s"the sun is ${Math.round(-high)}° under the horizon, ${if (high > night) "dusk" else "night"}"
  }
}
