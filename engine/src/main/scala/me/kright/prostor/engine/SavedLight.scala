package me.kright.prostor.engine

import me.kright.prostor.light.{LampShadows, LightSettings, PreciseShadows, ShadowBias, ShadowFilter, SunShadows}
import me.kright.prostor.view.SavedFields

/** [[LightSettings]] as lines of a file: `lampPixels = 4`, `sun.side = 2048`, `sun.bias.slope = 1`, and `sun = none` for what there is none of. */
private[engine] object SavedLight {
  def textOf(light: LightSettings): String = {
    SavedFields.textOf(light, without = "sun", "lamps", "precise") +
      (if (light.sun == null) noneOf("sun") else textOf("sun", light.sun, light.sun.bias)) +
      (if (light.lamps == null) noneOf("lamps") else textOf("lamps", light.lamps, light.lamps.bias)) +
      (if (light.precise == null) noneOf("precise") else textOf("precise", light.precise, light.precise.bias))
  }

  def read(saved: SavedFields): LightSettings = {
    val (light, sun, lamps, precise) = (LightSettings(), SunShadows(), LampShadows(), PreciseShadows())
    LightSettings(
      sun = part(saved, "sun")(of => SunShadows(
        side = of.read("side", sun.side)(_.toIntOption),
        levels = of.read("levels", sun.levels)(_.toIntOption),
        nearest = of.read("nearest", sun.nearest)(_.toDoubleOption),
        ratio = of.read("ratio", sun.ratio)(_.toDoubleOption),
        band = of.read("band", sun.band)(_.toDoubleOption),
        filter = filterOf(of),
        bias = biasOf(of),
        leastLux = of.read("leastLux", sun.leastLux)(_.toDoubleOption))),
      lamps = part(saved, "lamps")(of => LampShadows(
        megabytes = of.read("megabytes", lamps.megabytes)(_.toIntOption),
        texelsAFrame = of.read("texelsAFrame", lamps.texelsAFrame)(_.toIntOption),
        side = of.read("side", lamps.side)(_.toIntOption),
        filter = filterOf(of),
        bias = biasOf(of))),
      precise = part(saved, "precise")(of => PreciseShadows(
        megabytes = of.read("megabytes", precise.megabytes)(_.toIntOption),
        boxes = of.read("boxes", precise.boxes)(_.toIntOption),
        side = of.read("side", precise.side)(_.toIntOption),
        lamps = of.read("lamps", precise.lamps)(_.toIntOption),
        lampSide = of.read("lampSide", precise.lampSide)(_.toIntOption),
        finestTexel = of.read("finestTexel", precise.finestTexel)(_.toDoubleOption),
        filter = filterOf(of),
        bias = biasOf(of))),
      lampPixels = saved.read("lampPixels", light.lampPixels)(_.toDoubleOption))
  }

  private def noneOf(name: String): String = s"$name = ${SavedFields.none}\n"

  private def textOf(name: String, part: Product, bias: ShadowBias): String = {
    (SavedFields.textOf(part, without = "bias").linesIterator ++ SavedFields.textOf(bias).linesIterator.map("bias." + _)).map(line => s"$name.$line\n").mkString
  }

  private def filterOf(saved: SavedFields): ShadowFilter = saved.read("filter", ShadowFilter.Tent7)(name => ShadowFilter.values.find(_.toString == name))

  private def biasOf(saved: SavedFields): ShadowBias = {
    val (of, bias) = (saved.under("bias."), ShadowBias())
    ShadowBias(
      steps = of.read("steps", bias.steps)(_.toDoubleOption),
      texels = of.read("texels", bias.texels)(_.toDoubleOption),
      slope = of.read("slope", bias.slope)(_.toDoubleOption))
  }

  private def part[T](saved: SavedFields, name: String)(read: SavedFields => T): T | Null = {
    if (saved.read(name, default = false)(value => Option.when(value == SavedFields.none)(true))) null else read(saved.under(s"$name."))
  }
}
