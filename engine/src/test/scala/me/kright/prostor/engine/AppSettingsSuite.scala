package me.kright.prostor.engine

import me.kright.prostor.light.{LampShadows, LightSettings, PreciseShadows, ShadowBias, ShadowFilter, SunShadows}
import me.kright.prostor.monitors.{MonitorCount, MonitorRig, WindowSpread}
import me.kright.prostor.tone.Screen
import me.kright.prostor.raytracing.RaySettings
import me.kright.prostor.vulkan.{VulkanDeviceSuite, VulkanFormat, VulkanSignal}

import scala.collection.immutable.ArraySeq
import scala.util.Try

class AppSettingsSuite extends VulkanDeviceSuite {
  private val other = AppSettings(samples = 2, color = VulkanFormat.B10G11R11Float, scale = 0.75, border = 16, vsync = false, variableRate = true, rateLimit = 72.5, lodPixels = 2.5, lodBand = 0, skipsCovered = false, cullsMeshlets = false,
    light = LightSettings(sun = SunShadows(side = 1024, levels = 5, nearest = 8, ratio = 4, band = 0.2, filter = ShadowFilter.Tent5, bias = ShadowBias(0.5, 2, 3), leastLux = 1),
      lamps = LampShadows(megabytes = 32, texelsAFrame = 1 << 20, side = 512, filter = ShadowFilter.Hardware, bias = ShadowBias(texels = 0)), precise = null, lampPixels = 3),
    rays = RaySettings(perPixel = 2, turns = 1, hasGlass = false, metres = 100, mostRoughness = 0.2, leastShare = 0.01, trianglesAFrame = 50_000),
    eye = EyeSettings(glare = 3, age = 71, pigmentation = 1.1, toLight = 0.2, toDark = 9, slowWithin = 0.5, leastNits = 0.5, dayRise = 0.4, brightBias = 0.7, highlightsFrom = 0.35, colorShare = 0.5, toColor = 3), hidesBands = true,
    screens = Map("DP-0, 597x336 mm" -> Screen(VulkanSignal.Hdr10, white = 180, peak = 900), "a = b, 0x0 mm (2)" -> Screen(gamma = 1.2)),
    rigs = Map("DP-2, 526x296 mm" -> MonitorRig(MonitorCount.Three, width = 0.526, frame = 0.008), "DP-0, 597x336 mm" -> MonitorRig(eyesUp = 0.048, scaleOfOne = 0.5)), spread = WindowSpread.Three)

  test("settings come back from their text; every one of them is in it") {
    assert(AppSettings.parse(other.text) == other)
    assert(AppSettings().productIterator.zip(other.productIterator).forall((default, own) => !default.equals(own)))
    assert(other.text.linesIterator.next() == "samples = 2")
  }

  test("lines beside other settings make these of them, also where one has a kind of shadows and the other has none") {
    val dark = other.copy(light = LightSettings(sun = null, lamps = null))
    for (from <- ArraySeq(AppSettings(), other.copy(rigs = Map.empty, screens = Map.empty), dark.copy(rigs = Map.empty, screens = Map.empty)); to <- ArraySeq(other, dark, from))
      assert(from.changedBy(to.textBeside(from)) == to)
    assert(AppSettings(scale = 0.5).textBeside(AppSettings()) == "scale = 0.5\n" && other.textBeside(other).isEmpty)
  }

  test("light: a kind of shadows without a line is by default, one that is none has a line that says so, one with a line for a part has the rest by default") {
    assert(AppSettings.parse("samples = 2").light == LightSettings())
    val none = AppSettings(light = LightSettings(sun = null, lamps = null, precise = PreciseShadows(megabytes = 16, boxes = 2, side = 512, lamps = 2, lampSide = 4096, finestTexel = 0.001,
      filter = ShadowFilter.Tent5, bias = ShadowBias(slope = 4))))
    assert(none.text.linesIterator.count(_.startsWith("light.")) == 13 && none.text.contains("light.sun = none\nlight.lamps = none\nlight.precise.megabytes = 16\n"))
    assert(AppSettings.parse(none.text) == none)
    assert(AppSettings.parse("light.sun.side = 1024\nlight.sun.filter = Hardware\nlight.sun.bias.slope = 2").light ==
      LightSettings(sun = SunShadows(side = 1024, filter = ShadowFilter.Hardware, bias = ShadowBias(slope = 2))))
    assert(AppSettings.parse("light.sun.filter = Penumbra").light == LightSettings().withFilter(ShadowFilter.Penumbra))
    for ((line, refusal) <- Seq("light.lamps.filter = Penumbra" -> "of the sun alone", "light.sun.side = wide" -> "settings: light.sun.side = wide", "light.lamps.filter = Soft" -> "settings: light.lamps.filter = Soft", "light.sun.side = 1000" -> "1000 texels", "light.sun.ratio = 1" -> "from 1.25 to 10",
      "light.sun.band = 0.6" -> "from 0 to 0.5", "light.sun.leastLux = -1" -> "weaker than -1.0 lux", "light.precise.bias.slope = -1" -> "from 0 to 100")) {
      assert(intercept[IllegalArgumentException](AppSettings.parse(line)).getMessage.nn.contains(refusal))
    }
  }

  test("rays: what has no line is by default, and a number that cannot be is refused") {
    assert(AppSettings.parse("rays.perPixel = 2").rays == RaySettings(perPixel = 2))
    assert(RaySettings().productIterator.zip(other.rays.productIterator).forall((default, own) => !default.equals(own)))
    for ((line, refusal) <- Seq("rays.turns = many" -> "settings: rays.turns = many", "rays.perPixel = 1000" -> "rays: 1000 a pixel", "rays.turns = 0" -> "rays: 0 turns", "rays.metres = NaN" -> "rays: they go NaN m")) {
      assert(intercept[IllegalArgumentException](AppSettings.parse(line)).getMessage.nn.contains(refusal))
    }
  }

  test("eye: what has no line is by default; a number of a file that is out of its range is the nearest in it, one without a nearest is by default") {
    assert(AppSettings.parse("eye.brightBias = 1").eye == EyeSettings(brightBias = 1))
    assert(EyeSettings().productIterator.zip(other.eye.productIterator).forall((default, own) => !default.equals(own)))
    for ((line, mended) <- Seq("glare = 101" -> EyeSettings(glare = 100), "age = 121" -> EyeSettings(age = 120), "pigmentation = 2" -> EyeSettings(pigmentation = 1.2), "slowWithin = -1" -> EyeSettings(slowWithin = 0),
      "dayRise = 2" -> EyeSettings(dayRise = 1), "brightBias = 2" -> EyeSettings(brightBias = 1), "highlightsFrom = 0.19" -> EyeSettings(highlightsFrom = 0.2), "highlightsFrom = 1" -> EyeSettings(highlightsFrom = 0.9), "colorShare = 1.5" -> EyeSettings(colorShare = 1)))
      assert(AppSettings.parse(s"eye.$line").eye == mended)
    for (name <- EyeSettings().productElementNames; none <- Seq("NaN", "Infinity", "-Infinity")) assert(AppSettings.parse(s"eye.$name = $none").eye == EyeSettings())
    for (name <- Seq("toLight", "toDark", "leastNits", "toColor"); none <- Seq("0", "-1")) assert(AppSettings.parse(s"eye.$name = $none").eye == EyeSettings())
    assert(intercept[IllegalArgumentException](AppSettings.parse("eye.toLight = slowly")).getMessage == "settings: eye.toLight = slowly")
  }

  test("eye: a program is refused a number out of its range, with its name") {
    for ((make, refusal) <- Seq[(() => EyeSettings, String)]((() => EyeSettings(toLight = 0)) -> "toLight 0.0", (() => EyeSettings(toDark = Double.NaN)) -> "toDark NaN", (() => EyeSettings(slowWithin = -1)) -> "slowWithin -1.0", (() => EyeSettings(leastNits = 0)) -> "leastNits 0.0",
      (() => EyeSettings(toColor = Double.PositiveInfinity)) -> "toColor Infinity", (() => EyeSettings(glare = 101)) -> "glare 101.0, and it is from 0.0 to 100.0", (() => EyeSettings(age = 121)) -> "age 121.0, and it is from 0.0 to 120.0",
      (() => EyeSettings(pigmentation = 1.3)) -> "pigmentation 1.3, and it is from 0.0 to 1.2", (() => EyeSettings(dayRise = 1.5)) -> "dayRise 1.5, and it is from 0.0 to 1.0", (() => EyeSettings(brightBias = Double.NaN)) -> "brightBias NaN, and it is from 0.0 to 1.0",
      (() => EyeSettings(highlightsFrom = 0.19)) -> "highlightsFrom 0.19, and it is from 0.2 to 0.9", (() => EyeSettings(highlightsFrom = 1)) -> "highlightsFrom 1.0, and it is from 0.2 to 0.9", (() => EyeSettings(colorShare = -0.1)) -> "colorShare -0.1, and it is from 0.0 to 1.0"))
      assert(intercept[IllegalArgumentException](make()).getMessage.nn.endsWith(s"eye: $refusal"))
  }

  test("a file of another version is read: what it lacks is by default, what is unknown is passed over; a value that is none is refused with its name") {
    assert(AppSettings.parse("wings = 3\n\nscale = 0.5") == AppSettings(scale = 0.5))
    assert(intercept[IllegalArgumentException](AppSettings.parse("vsync = maybe")).getMessage == "settings: vsync = maybe")
  }

  test("a file without a screen or a rig, or with one whose lines are cut by hand, is read; a number that is none is refused with the place of it") {
    assert(AppSettings.parse("samples = 2").screens.isEmpty)
    assert(AppSettings.parse("screen.7 = DP-1\nscreen.7.gamma = 1.5\nscreen.7.wings = 2\nscreen.3.gamma = 2\nscreen.x = DP-2").screens == Map("DP-1" -> Screen(gamma = 1.5)))
    assert(intercept[IllegalArgumentException](AppSettings.parse("screen.1 = DP-1\nscreen.1.gamma = much")).getMessage == "settings: screen.1.gamma = much")
    assert(AppSettings.parse("rig.2 = DP-1\nrig.2.count = Three\nrig.2.wings = 2").rigs == Map("DP-1" -> MonitorRig(MonitorCount.Three)))
    assert(intercept[IllegalArgumentException](AppSettings.parse("rig.1 = DP-1\nrig.1.frame = wide")).getMessage == "settings: rig.1.frame = wide")
  }

  cardTest("no number that a file is read with stops a program that asks for the nearest: what cannot be is mended, the rest is kept") { card =>
    val limits = new AppLimits(card)
    val numbers = AppSettings().text.linesIterator.map(_.split(" = ").nn).collect { case Array(name, value) if value.nn.toDoubleOption.nonEmpty => name.nn }.toSeq
    val read = for (name <- numbers; value <- Seq("NaN", "Infinity", "-Infinity", "-1", "0", "2", "1e9"); settings <- Try(AppSettings(eye = EyeSettings(dayRise = 0.6)).changedBy(s"$name = $value\nvsync = false")).toOption) yield {
      val nearest = limits.nearest(settings)
      limits.require(nearest)
      assert(!nearest.vsync && (name == "eye.dayRise" || nearest.eye.dayRise == 0.6))
      name
    }
    assert((Set("scale", "rateLimit", "lodPixels", "lodBand") ++ EyeSettings().productElementNames.map(name => s"eye.$name")).subsetOf(read.toSet))
    assert(limits.nearest(AppSettings(scale = 5, border = -1)) == AppSettings(scale = 2))
    assert(limits.nearest(AppSettings(lodPixels = 0, scale = Double.NaN)) == AppSettings())
  }

  cardTest("the limits of a card offer what it takes, and the nearest to what it does not; that is refused with its name") { card =>
    val limits = new AppLimits(card)
    assert(limits.colors.contains(VulkanFormat.Rgba16Float))
    for (color <- limits.colors; samples <- limits.samples(color)) limits.require(AppSettings(samples, color))
    for (wrong <- Seq(AppSettings(samples = 3), AppSettings(samples = 64), AppSettings(color = VulkanFormat.Rgba8), AppSettings(scale = 5), AppSettings(scale = 0), AppSettings(border = -1), AppSettings(border = 257), AppSettings(rateLimit = 14), AppSettings(rateLimit = 1001), AppSettings(rateLimit = -1), AppSettings(rateLimit = Double.NaN))) {
      assert(intercept[IllegalArgumentException](limits.require(wrong)).getMessage.startsWith("settings: "))
      limits.require(limits.nearest(wrong))
    }
    assert(limits.nearest(AppSettings(samples = 7)).samples == limits.samples(VulkanFormat.Rgba16Float).filter(_ <= 7).max)
    for ((wrong, name) <- Seq(AppSettings(lodPixels = 0) -> "lodPixels 0.0", AppSettings(lodBand = -0.1) -> "lodBand -0.1", AppSettings(lodBand = Double.NaN) -> "lodBand NaN"))
      assert(intercept[IllegalArgumentException](limits.require(wrong)).getMessage == s"settings: $name")
  }
}
