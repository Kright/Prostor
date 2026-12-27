package me.kright.prostor.engine.panel

import imgui.ImGui
import me.kright.prostor.engine.{AppQuality, AppSettings, ProstorApp, given}
import me.kright.prostor.light.{LampShadows, PreciseShadows, ShadowFilter, SunShadows}
import me.kright.prostor.vulkan.VulkanFormat

import scala.collection.immutable.ArraySeq

/** The settings of an app to be tried by hand, and the pattern of a menu: it offers what the card can do and asks the app for it. What costs the most stands first; what a line
 * gives and takes is told under the mouse. */
final class SettingsPanel(app: ProstorApp) {
  private var gpuMs = 0.0

  /** inside a window of ImGui, between `nextFrame` and `draw` */
  def draw(): Unit = {
    drawState()
    drawQuality()
    ImGui.separatorText("image")
    drawPicture()
    ImGui.separatorText("shadows")
    drawShadows()
    if (app.limits.hasRays) {
      ImGui.separatorText("ray tracing")
      drawRays()
    }
    ImGui.separatorText("exposure")
    drawEye()
    ImGui.separatorText("display")
    drawDisplay()
  }

  /** beside each other, what is asked for and what it costs now */
  private def drawState(): Unit = {
    val frame = app.frames.history.completed
    if (frame != null && frame.gpuNs >= 0) gpuMs += (frame.gpuNs * 1e-6 - gpuMs) * (if (gpuMs == 0) 1 else 1 - Math.exp(-3 * app.dt))
    val failure = app.settingsFailure
    ImGui.text(f"GPU $gpuMs%.1f ms a frame, ${app.width}x${app.height}${if (app.isChanging) ", changing" else ""}${if (app.shadersInWork > 0) s", ${app.shadersInWork} shaders to be made" else ""}")
    if (failure != null) ImGui.textWrapped(s"given up: ${failure.getMessage}")
  }

  private def drawQuality(): Unit = {
    val offered = AppQuality.values
    for (quality <- offered) {
      if (quality != offered.head) ImGui.sameLine()
      val settings = app.limits.nearest(quality.of(app.settings))
      if (ImGui.radioButton(SettingsPanel.nameOf(quality), settings == app.settings)) app.settings = settings
      ImGui.setItemTooltip("the picture and the shadows at once; the eye and the display stay")
    }
  }

  private def drawPicture(): Unit = {
    val limits = app.limits
    val settings = app.settings
    val eye = settings.eye
    choice("render scale", SettingsPanel.scales, settings.scale, "pixels of the picture for one of the window, along a side: over 100 % is the smoothest and the dearest, under it the cheapest")(
      scale => settings.copy(scale = scale), SettingsPanel.percent)
    choice("MSAA", limits.samples(settings.color), settings.samples, "anti-aliasing by so many samples of a pixel: edges without teeth, for memory and some time of the GPU")(
      samples => settings.copy(samples = samples), samples => if (samples == 1) "off" else s"${samples}x")
    choice("color format", limits.colors, settings.color, "how a pixel is kept: 32 bits are quicker on a weak card, 64 have finer steps in the dark")(
      color => limits.nearest(settings.copy(color = color)), color => if (color == VulkanFormat.Rgba16Float) "64 bit" else "32 bit")
    if (limits.choosesLods) {
      choice("LOD error", SettingsPanel.lodPixels, settings.lodPixels, "level of detail: by how many pixels a simpler mesh may be off. Fewer are finer, and more triangles")(
        pixels => settings.copy(lodPixels = pixels), pixels => s"${SettingsPanel.short(pixels)} px")
      choice("  LOD transition", SettingsPanel.lodBands, settings.lodBand, "over which share of the distance one mesh goes over into another; instant is a jump")(
        band => settings.copy(lodBand = band), band => if (band == 0) "instant" else SettingsPanel.percent(band))
    }
    choice("bloom", SettingsPanel.glares, eye.glare, "the glare of bright lights: 1 is that of an eye")(glare => settings.copy(eye = eye.copy(glare = glare)), SettingsPanel.orNone)
    choice("  eye age", SettingsPanel.eyeAges, eye.age, "years: the halo is wider and brighter in an old eye")(years => settings.copy(eye = eye.copy(age = years)), SettingsPanel.short)
    choice("  eye color", SettingsPanel.pigmentations, eye.pigmentation, "a light eye scatters more than a dark one")(
      pigmentation => settings.copy(eye = eye.copy(pigmentation = pigmentation)), pigmentation => SettingsPanel.eyeColors(SettingsPanel.pigmentations.indexOf(pigmentation)))
    choice("overscan", SettingsPanel.borders, settings.border, "drawn around the window and not shown: the halo of a lamp stays when the lamp has left the picture")(
      border => settings.copy(border = border), border => if (border == 0) "off" else s"$border px")
    switch("dithering", settings.hidesBands, "half a step of 8 bits in a pattern: no bands in skies and fog")(isOn => settings.copy(hidesBands = isOn))
    switch("occlusion culling", settings.skipsCovered, "things behind others are not drawn: the picture is the same, and nearly always cheaper")(isOn => settings.copy(skipsCovered = isOn))
    if (limits.hasMeshlets) switch("meshlet culling", settings.cullsMeshlets, "pieces of dense meshes that are not seen are not drawn: the picture is the same, cheaper near such things and a little dearer elsewhere")(
      isOn => settings.copy(cullsMeshlets = isOn))
  }

  private def drawShadows(): Unit = {
    val settings = app.settings
    val light = settings.light
    choice("sun resolution", SettingsPanel.shadowSides, if (light.sun == null) 0 else light.sun.side, "texels along a map: twice as many are twice as sharp, for four times the memory")(side =>
      settings.copy(light = light.copy(sun = if (side == 0) null else (if (light.sun == null) SunShadows() else light.sun).copy(side = side))), SettingsPanel.orNone)
    if (light.sun != null) choice("  distance", SettingsPanel.reaches, SunReach.values.indexWhere(_.in(light.sun) == light.sun), "farther things have no shadows: less far is less memory, and the shadows near by are a little coarser")(
      reach => settings.copy(light = light.copy(sun = SunReach.fromOrdinal(reach).in(light.sun))), SunReach.fromOrdinal(_).words)
    if (light.sun != null) switch("  moon shadows", light.sun.leastLux < SettingsPanel.moreThanMoon, "without them a night is a little cheaper, and what the moon lights is lit through walls")(
      isOn => settings.copy(light = light.copy(sun = light.sun.copy(leastLux = if (isOn) 0 else SettingsPanel.moreThanMoon))))
    choice("lamp shadows, MB", SettingsPanel.lampMegabytes, if (light.lamps == null) 0 else light.lamps.megabytes, "memory for the shadow maps of all lamps: with little of it far lamps have coarse ones")(
      megabytes => settings.copy(light = light.copy(lamps =
        if (megabytes == 0) null else (if (light.lamps == null) LampShadows() else light.lamps).copy(megabytes = megabytes))), SettingsPanel.orNone)
    if (light.precise != null) choice("  in the cockpit", SettingsPanel.cabinSides, light.precise.lampSide, "texels along the map of a lamp for what is near the eye: 4096 is sharp on a dashboard, for 136 MB")(
      side => settings.copy(light = light.copy(precise = SettingsPanel.withCabin(light.precise, side))), side => s"$side")
    choice("filtering", SettingsPanel.filters, ShadowFilter.values.indexWhere(filter => light.withFilter(filter) == light), "how many texels are mixed at an edge, for each pixel of the picture; penumbra, as PCSS: the farther the thing, the wider, by the sun alone")(
      filter => settings.copy(light = light.withFilter(ShadowFilter.fromOrdinal(filter))), filter => SettingsPanel.nameOf(ShadowFilter.fromOrdinal(filter)))
  }

  private def drawRays(): Unit = {
    val settings = app.settings
    val rays = settings.rays
    choice("rays per pixel", SettingsPanel.raysPerPixel, rays.perPixel, "reflections in mirrors and in what is glossy: more rays are calmer, and as much dearer")(
      perPixel => settings.copy(rays = rays.copy(perPixel = perPixel)), SettingsPanel.orNone)
    switch("glass in reflections", rays.hasGlass, "rays stop at each pane too")(isOn => settings.copy(rays = rays.copy(hasGlass = isOn)))
  }

  private def drawEye(): Unit = {
    val settings = app.settings
    val eye = settings.eye
    choice("light adaptation", SettingsPanel.toLight, eye.toLight, "how soon the eye gets used to more light")(seconds => settings.copy(eye = eye.copy(toLight = seconds)), SettingsPanel.seconds)
    choice("dark adaptation", SettingsPanel.toDark, eye.toDark, "how soon the eye gets used to less light")(seconds => settings.copy(eye = eye.copy(toDark = seconds)), SettingsPanel.seconds)
    choice("  slow range, EV", SettingsPanel.slowWithin, eye.slowWithin, "nearer than so many stops it is slow, and does not follow each lantern of a street")(
      stops => settings.copy(eye = eye.copy(slowWithin = stops)), SettingsPanel.short)
    choice("min luminance", SettingsPanel.leastNits, eye.leastNits, "cd/m²: it gets used to nothing darker. A black night with 1, a night as bright as it can be with 0.00001")(
      nits => settings.copy(eye = eye.copy(leastNits = nits)), nits => if (nits < 0.001) "0.00001" else SettingsPanel.short(nits))
    choice("daylight boost", SettingsPanel.dayRises, eye.dayRise, "how much brighter than a field clouds and snow in the sun are shown: when it is off all are a middle grey, 0.6 is for a flight among clouds")(
      power => settings.copy(eye = eye.copy(dayRise = power)), SettingsPanel.orNone)
    choice("highlight weight", SettingsPanel.brightBiases, eye.brightBias, "how far what is bright outweighs what is dark: with 1 a sunny road is not burnt out from a dark cabin, but by night a few lamps darken the street")(
      power => settings.copy(eye = eye.copy(brightBias = power)), SettingsPanel.orNone)
    choice("highlight knee", SettingsPanel.highlightsFrom, eye.highlightsFrom, "of the most the display shows: what is brighter is squeezed together to fit. With 30 % clouds in the sun are less white, and the road stays as it is")(
      share => settings.copy(eye = eye.copy(highlightsFrom = share)), SettingsPanel.percent)
    choice("white balance", SettingsPanel.colorShares, eye.colorShare, "how far the eye takes the light of a lamp or of an evening for white")(
      share => settings.copy(eye = eye.copy(colorShare = share)), SettingsPanel.percent)
    choice("  adaptation", SettingsPanel.toColor, eye.toColor, "how soon")(seconds => settings.copy(eye = eye.copy(toColor = seconds)), SettingsPanel.seconds)
  }

  private def drawDisplay(): Unit = {
    val settings = app.settings
    switch("vertical sync", settings.vsync, "vertical synchronization, VSync: whole frames; without it they come sooner and may be torn")(isOn => settings.copy(vsync = isOn))
    ImGui.sameLine()
    switch("VRR", settings.variableRate, "variable refresh rate, G-SYNC, FreeSync: the display shows a frame when it is ready")(isOn => settings.copy(variableRate = isOn))
    choice("FPS limit", SettingsPanel.rateLimits, settings.rateLimit, "no more than these, for a cool and quiet machine")(rate => settings.copy(rateLimit = rate), SettingsPanel.orNone)
  }

  private def choice[T](name: String, offered: ArraySeq[T], chosen: T, hint: String = "")(asked: T => AppSettings, text: T => String)(using CanEqual[T, T]): Unit =
    PanelChoice.draw(name, offered, chosen, hint)(value => app.settings = asked(value), text)

  private def switch(name: String, isOn: Boolean, hint: String)(asked: Boolean => AppSettings): Unit = {
    if (ImGui.checkbox(name, isOn)) app.settings = asked(!isOn)
    ImGui.setItemTooltip(hint)
  }
}


private object SettingsPanel {
  private val scales = ArraySeq(0.5, 0.7, 1.0, 1.5, 2.0)
  private val borders = ArraySeq(0, 16, 64)
  private val rateLimits = ArraySeq(0.0, 30.0, 60.0, 90.0, 120.0)
  private val lodPixels = ArraySeq(0.5, 1.0, 2.0, 4.0)
  private val lodBands = ArraySeq(0.0, 0.01, 0.02, 0.05)
  /** lux of [[SunShadows.leastLux]]: a full moon gives 0.3 */
  private val moreThanMoon = 1.0
  /** 0 for none */
  private val shadowSides = ArraySeq(0, 1024, 2048, 4096)
  private val lampMegabytes = ArraySeq(0, 32, 80, 128, 256)
  private val cabinSides = ArraySeq(1024, 2048, 4096)
  private val reaches = ArraySeq.from(SunReach.values.indices)
  private val filters = ArraySeq.from(ShadowFilter.values.indices)
  private val raysPerPixel = ArraySeq(0, 1, 2, 4)
  private val glares = ArraySeq(0.0, 0.5, 1.0, 3.0, 10.0)
  private val eyeAges = ArraySeq(20.0, 25.0, 30.0, 40.0, 50.0, 60.0)
  private val pigmentations = ArraySeq(0.0, 0.5, 1.0, 1.2)
  private val eyeColors = ArraySeq("black", "brown", "blue", "light blue")
  private val toLight = ArraySeq(0.2, 0.7, 2.0)
  private val toDark = ArraySeq(1.0, 4.0, 15.0)
  private val slowWithin = ArraySeq(0.0, 1.0, 2.0, 3.0)
  private val leastNits = ArraySeq(1e-5, 0.1, 1.0)
  private val dayRises = ArraySeq(0.0, 0.3, 0.6)
  private val brightBiases = ArraySeq(0.0, 0.5, 1.0)
  private val highlightsFrom = ArraySeq(0.2, 0.3, 0.45, 0.6, 0.9)
  private val colorShares = ArraySeq(0.0, 0.25, 0.5, 0.75, 1.0)
  private val toColor = ArraySeq(1.0, 10.0, 60.0)

  /** four lamps and the sun have room, and texels as small as such a side has them over a dashboard */
  private def withCabin(precise: PreciseShadows, side: Int): PreciseShadows = side match {
    case 4096 => precise.copy(lampSide = side, megabytes = 136, finestTexel = 0.0007)
    case 2048 => precise.copy(lampSide = side, megabytes = 48, finestTexel = 0.0007)
    case _ => precise.copy(lampSide = side, megabytes = 24, finestTexel = 0.0015)
  }

  private def nameOf(quality: AppQuality): String = quality match {
    case AppQuality.Light => "low"
    case AppQuality.Usual => "medium"
    case AppQuality.Finest => "high"
  }

  private def nameOf(filter: ShadowFilter): String = filter match {
    case ShadowFilter.Hardware => "hard"
    case ShadowFilter.Tent5 => "soft"
    case ShadowFilter.Tent7 => "softer"
    case ShadowFilter.Penumbra => "penumbra"
  }

  private def short(value: Double): String = if (value == value.toLong) s"${value.toLong}" else s"$value"

  private def percent(share: Double): String = s"${Math.round(share * 100)} %"

  private def seconds(value: Double): String = s"${short(value)} s"

  private def orNone(value: Double): String = if (value == 0) "off" else short(value)

  private def orNone(value: Int): String = if (value == 0) "off" else s"$value"
}
