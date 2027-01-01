package me.kright.prostor.scenery

import me.kright.prostor.model.LinearColor

/** What shaders are told of numbers and colours that stand in the code. */
private[scenery] object GlslConstants {
  def colors(name: String, of: Iterable[LinearColor]): String =
    s"const vec3 $name[${of.size}] = vec3[](${of.map(color => s"vec3(${color.r}, ${color.g}, ${color.b})").mkString(", ")});\n"

  /** `const int coverSand = 7;` and so on */
  def ordinals(prefix: String, of: Array[? <: scala.reflect.Enum]): String = of.map(value => s"const int $prefix$value = ${value.ordinal};\n").mkString
}
