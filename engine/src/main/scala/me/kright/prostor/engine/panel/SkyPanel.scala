package me.kright.prostor.engine.panel

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.given
import me.kright.prostor.sky.{Clouds, EarthSky, SkyClock}

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import scala.collection.immutable.ArraySeq

/** The hour, the day, the place, the moon and the clouds of an [[EarthSky]], to be tried by hand. Those of time are there for a sky with a [[SkyClock]]. */
final class SkyPanel(sky: EarthSky) {
  private val hour = new PanelSlider("time of day", 0, SkyPanel.lastMinute, "%.2f")
  private val day = new PanelSlider("day of the year", 1, 365, "%.0f")
  private val latitude = new PanelSlider("latitude", -90, 90, "%.0f°")
  private val moon = new PanelSlider("moon phase", 0, 1, "%.2f")
  private val cover = new PanelSlider("cloud cover", 0, 1, "%.2f")
  private val base = new PanelSlider("cloud base", 200, 4000, "%.0f m")
  private val thickness = new PanelSlider("thickness", 100, 4000, "%.0f m")
  private val east = new PanelSlider("wind to the east", -40, 40, "%.0f m/s")
  private val south = new PanelSlider("wind to the south", -40, 40, "%.0f m/s")
  private val seed = new PanelSlider("seed", 1, 20, "%.0f")
  private val high = new PanelSlider("high clouds", 0, 1, "%.2f")

  /** inside a window of ImGui, between `nextFrame` and `draw` */
  def draw(): Unit = {
    val clock = sky.clock
    if (clock == null) ImGui.textWrapped("the program sets the hour itself: a sky made with a `SkyClock` has it here") else drawTime(clock)
    val clouds = sky.clouds
    if (clouds != null) drawClouds(clouds)
  }

  private def drawTime(clock: SkyClock): Unit = {
    def byHand(change: => Unit): Unit = {
      change
      clock.isByHand = true
    }

    hour.draw(clock.solarHour, SkyPanel.textOf(clock.solarHour))(value => byHand(clock.solarHour = value))
    ImGui.alignTextToFramePadding()
    ImGui.text("time speed")
    for ((pace, name) <- SkyPanel.paces) {
      ImGui.sameLine()
      if (ImGui.radioButton(name, clock.pace == pace)) byHand(clock.pace = pace)
    }
    if (!SkyPanel.paces.exists(_._1 == clock.pace)) {
      ImGui.sameLine()
      ImGui.text(f"×${clock.pace}%.0f")
    }
    val dayOfYear = Math.floorMod(clock.dayOfYear - 1, 365) + 1
    day.draw(dayOfYear, SkyPanel.dateOf(dayOfYear))(value => byHand(clock.dayOfYear = value.round.toInt))
    latitude.draw(Math.toDegrees(clock.latitude))(value => byHand(clock.latitude = Math.toRadians(value)))

    val phase = clock.moonPhase
    if (ImGui.checkbox("moon phase by the date", phase == null)) byHand(clock.moonPhase = if (phase == null) 0.5 else null)
    if (phase != null) moon.draw(phase, SkyPanel.moonOf(phase))(value => byHand(clock.moonPhase = value))
    if (clock.isByHand && ImGui.button("reset to the time of the program")) clock.isByHand = false
  }

  private def drawClouds(clouds: Clouds): Unit = {
    ImGui.separatorText("clouds")
    cover.draw(clouds.cover)(value => sky.clouds = clouds.copy(cover = value))
    base.draw(clouds.base)(value => sky.clouds = clouds.copy(base = value))
    thickness.draw(clouds.thickness)(value => sky.clouds = clouds.copy(thickness = value))
    east.draw(clouds.wind.x)(value => sky.clouds = clouds.copy(wind = Pga3dVector(value, 0, clouds.wind.z)))
    south.draw(clouds.wind.z)(value => sky.clouds = clouds.copy(wind = Pga3dVector(clouds.wind.x, 0, value)))
    seed.draw(clouds.seed)(value => sky.clouds = clouds.copy(seed = value.round.toInt))
    high.draw(clouds.high.cover)(value => sky.clouds = clouds.copy(high = clouds.high.copy(cover = value)))
  }
}


private[engine] object SkyPanel {
  private val lastMinute = 23.999
  private val paces = ArraySeq(0.0 -> "paused", 1.0 -> "×1", 60.0 -> "×60", 600.0 -> "×600")
  private val date = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)

  def textOf(hour: Double): String = {
    val minutes = (hour * 60).toInt
    f"${minutes / 60}%02d:${minutes % 60}%02d"
  }

  def dateOf(dayOfYear: Int): String = LocalDate.ofYearDay(2026, dayOfYear).format(date)

  def moonOf(phase: Double): String = moons((phase * 8).round.toInt % 8)

  private val moons = ArraySeq("new", "a young crescent", "the first quarter", "nearly full", "full", "past full", "the last quarter", "an old crescent")
}
