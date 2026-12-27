package me.kright.prostor.engine

import me.kright.prostor.light.LightSettings
import me.kright.prostor.monitors.{MonitorRig, WindowSpread}
import me.kright.prostor.tone.{EyeGlare, EyeTone, Glare, Screen}
import me.kright.prostor.view.SavedFields
import me.kright.prostor.raytracing.RaySettings
import me.kright.prostor.scene.SceneMirroring
import me.kright.prostor.vulkan.VulkanFormat

/**
 * What a player may change in a menu while the program runs, for a [[ProstorApp]] of any device: [[AppLimits]] tells what one of them can do.
 *
 * @param samples    of a pixel; 1 for no antialiasing
 * @param color      one of `HdrPicture.colorFormats`
 * @param scale      pixels of the picture for one of the window, 0.25 to 2
 * @param border     pixels of a window drawn beyond the edges of the displays, behind the frames between them too, 0 to 256: the halo of a lamp goes on while the lamp is there
 * @param vsync      whether the display is waited for; without it frames may be torn
 * @param variableRate whether the display shows a frame the moment it is ready (VRR, G-SYNC, FreeSync), which the player has to tell: with `vsync` frames come a
 *                   little slower than its highest rate then, and `dt` is the time that has passed
 * @param rateLimit  frames a second at most, 15 to 1000; 0 for no limit
 * @param lodPixels  how far a simpler version of a mesh may be from the finest one, in pixels of the picture
 * @param lodBand    the switch to such a version goes on while the distance grows by this share; 0 for at once
 * @param skipsCovered whether things of the [[ProstorApp.scene]] that are behind others are found and not drawn; the picture is the same
 * @param cullsMeshlets whether pieces of its meshes that nobody sees are left out, for an app made with `hasMeshlets`; the picture is the same
 * @param light      how well shadows of the [[ProstorApp.scene]] are drawn, and what memory they may take
 * @param rays       of reflections, for an app made with `hasRays`
 * @param eye        how it sees, for an app that has an [[AppEye]]
 * @param hidesBands whether half a step of 8 bits is added in a pattern, by an [[AppEye]] too
 * @param screens    of the displays, by `AppWindow.display`; those that are not here now wait for their time
 * @param rigs       how monitors stand, by the display of the first window, of three by the middle one: [[AppMonitors.rig]]
 * @param spread     how far the first window goes over the monitors: F11 changes it, and with a file it begins as it was left */
final case class AppSettings(samples: Int = 4,
                             color: VulkanFormat = VulkanFormat.Rgba16Float,
                             scale: Double = 1,
                             border: Int = 0,
                             vsync: Boolean = true,
                             variableRate: Boolean = false,
                             rateLimit: Double = 0,
                             lodPixels: Double = 1,
                             lodBand: Double = 0.01,
                             skipsCovered: Boolean = true,
                             cullsMeshlets: Boolean = true,
                             light: LightSettings = LightSettings(),
                             rays: RaySettings = RaySettings(),
                             eye: EyeSettings = EyeSettings(),
                             hidesBands: Boolean = false,
                             screens: Map[String, Screen] = Map.empty,
                             rigs: Map[String, MonitorRig] = Map.empty,
                             spread: WindowSpread = WindowSpread.Window) derives CanEqual {
  /** the neutral one for a display that nobody has set */
  def screen(display: String): Screen = screens.getOrElse(display, Screen.neutral)

  def withScreen(display: String, screen: Screen): AppSettings = copy(screens = screens.updated(display, screen))

  /** for a file: a line for each, `samples = 4`, and for each display `screen.1 = DP-0, 597x336 mm`, `screen.1.gamma = 1.1`; so for a rig */
  def text: String =
    SavedFields.textOf(this, without = "light", "rays", "eye", "screens", "rigs") + AppSettings.under("light", SavedLight.textOf(light)) +
      AppSettings.under("rays", SavedFields.textOf(rays)) + AppSettings.under("eye", SavedFields.textOf(eye)) +
      AppSettings.textOf("screen", screens)(_.text) + AppSettings.textOf("rig", rigs)(_.text)

  /** these with other values, by lines as those of [[text]]. A group that is `none`, `light.sun = none`, is there again with any line of it, `light.sun.side = 1024` */
  def changedBy(lines: String): AppSettings = {
    val told = AppSettings.namesOf(lines)
    val kept = text.linesIterator.filterNot { line =>
      val group = s"${AppSettings.nameOf(line)}."
      line.endsWith(s"= ${SavedFields.none}") && told.exists(_.startsWith(group))
    }
    AppSettings.parse(s"${kept.mkString("\n")}\n$lines")
  }

  /** the lines of [[text]] by which `other.changedBy` makes these */
  def textBeside(other: AppSettings): String = {
    val before = other.text.linesIterator.toSet
    text.linesIterator.filterNot(before.contains).map(line => s"$line\n").mkString
  }

  private[engine] def mirroring: SceneMirroring = if (rays.perPixel > 0) SceneMirroring.World else SceneMirroring.Sky

  private[engine] def isSamePicture(other: AppSettings): Boolean = samples == other.samples && color == other.color && scale == other.scale && border == other.border
}


object AppSettings {
  /** the reverse of `text`: what is not named is as by default, unknown names are passed over */
  def parse(text: String): AppSettings = {
    val saved = new SavedFields(text, what = "settings")
    val default = AppSettings()

    AppSettings(
      samples = saved.read("samples", default.samples)(_.toIntOption),
      color = saved.read("color", default.color)(name => VulkanFormat.values.find(_.toString == name)),
      scale = saved.read("scale", default.scale)(_.toDoubleOption),
      border = saved.read("border", default.border)(_.toIntOption),
      vsync = saved.read("vsync", default.vsync)(_.toBooleanOption),
      variableRate = saved.read("variableRate", default.variableRate)(_.toBooleanOption),
      rateLimit = saved.read("rateLimit", default.rateLimit)(_.toDoubleOption),
      lodPixels = saved.read("lodPixels", default.lodPixels)(_.toDoubleOption),
      lodBand = saved.read("lodBand", default.lodBand)(_.toDoubleOption),
      skipsCovered = saved.read("skipsCovered", default.skipsCovered)(_.toBooleanOption),
      cullsMeshlets = saved.read("cullsMeshlets", default.cullsMeshlets)(_.toBooleanOption),
      light = SavedLight.read(saved.under("light.")),
      rays = raysOf(saved.under("rays.")),
      eye = eyeOf(saved.under("eye.")),
      hidesBands = saved.read("hidesBands", default.hidesBands)(_.toBooleanOption),
      screens = read(saved, "screen")(Screen.read),
      rigs = read(saved, "rig")(MonitorRig.read),
      spread = saved.read("spread", default.spread)(name => WindowSpread.values.find(_.toString == name)))
  }

  /** of the lines of a text */
  def namesOf(text: String): Set[String] = text.linesIterator.map(nameOf).toSet

  private def nameOf(line: String): String = line.takeWhile(_ != '=').trim

  private def raysOf(saved: SavedFields): RaySettings = {
    val default = RaySettings()
    RaySettings(
      perPixel = saved.read("perPixel", default.perPixel)(_.toIntOption),
      turns = saved.read("turns", default.turns)(_.toIntOption),
      hasGlass = saved.read("hasGlass", default.hasGlass)(_.toBooleanOption),
      metres = saved.read("metres", default.metres)(_.toDoubleOption),
      mostRoughness = saved.read("mostRoughness", default.mostRoughness)(_.toDoubleOption),
      leastShare = saved.read("leastShare", default.leastShare)(_.toDoubleOption),
      trianglesAFrame = saved.read("trianglesAFrame", default.trianglesAFrame)(_.toIntOption))
  }

  /** A number out of its range is the nearest in it, and what is no number, or has no nearest one, is as by default: a hand writes files too, and [[EyeSettings]] refuses it. */
  private def eyeOf(saved: SavedFields): EyeSettings = {
    val usual = EyeSettings()

    def within(name: String, usual: Double, least: Double, most: Double): Double = AppLimits.within(saved.read(name, usual)(_.toDoubleOption), least, most, usual)

    def aboveZero(name: String, usual: Double): Double = AppLimits.aboveZero(saved.read(name, usual)(_.toDoubleOption), usual)

    EyeSettings(
      glare = within("glare", usual.glare, 0, Glare.strongest),
      age = within("age", usual.age, 0, EyeGlare.oldest),
      pigmentation = within("pigmentation", usual.pigmentation, 0, EyeGlare.lightest),
      toLight = aboveZero("toLight", usual.toLight),
      toDark = aboveZero("toDark", usual.toDark),
      slowWithin = within("slowWithin", usual.slowWithin, 0, Double.MaxValue),
      leastNits = aboveZero("leastNits", usual.leastNits),
      dayRise = within("dayRise", usual.dayRise, 0, 1),
      brightBias = within("brightBias", usual.brightBias, 0, 1),
      highlightsFrom = within("highlightsFrom", usual.highlightsFrom, EyeTone.softest, EyeTone.hardest),
      colorShare = within("colorShare", usual.colorShare, 0, 1),
      toColor = aboveZero("toColor", usual.toColor))
  }

  private def under(group: String, lines: String): String = lines.linesIterator.map(line => s"$group.$line\n").mkString

  private def textOf[T](name: String, ofDisplays: Map[String, T])(text: T => String): String = {
    val all = for (((display, value), i) <- ofDisplays.toSeq.sortBy(_._1).zipWithIndex) yield {
      val number = s"$name.${i + 1}"
      s"$number = $display\n" + under(number, text(value))
    }
    all.mkString
  }

  private def read[T](saved: SavedFields, name: String)(value: SavedFields => T): Map[String, T] = {
    val numbers = saved.under(s"$name.").names.filter(_.toIntOption.nonEmpty)
    numbers.map(number => saved.read(s"$name.$number", default = "")(Some(_)) -> value(saved.under(s"$name.$number."))).toMap
  }
}
