package me.kright.prostor.osm

import me.kright.prostor.model.LinearColor

/** What mappers write in place of a number or a colour. */
private[osm] object TagNumbers {
  private val metric = """(-?\d+(?:[.,]\d+)?)\s*(m|metres|meters)?""".r
  private val feet = """(\d+(?:\.\d+)?)\s*(?:ft|feet|')\s*(?:(\d+(?:\.\d+)?)\s*(?:in|"|''))?""".r

  /** `12.5`, `12,5 m`, `40 ft`, `7'4"`; of `3;4` the first. NaN for none, or no number. */
  def metres(tags: Map[String, String], keys: String*): Double =
    keys.iterator.flatMap(tags.get).map(value => metresOf(value.takeWhile(_ != ';').trim.nn)).find(!_.isNaN).getOrElse(Double.NaN)

  private def metresOf(value: String): Double = value match {
    case metric(number: String, _) => number.replace(',', '.').nn.toDouble
    case feet(whole: String, inches) => (whole.toDouble + Option(inches).fold(0.0)(_.toDouble / 12)) * 0.3048
    case _ => Double.NaN
  }

  /** `#a0b`, `#aa00bb`, or a name of CSS that mappers use; null for others */
  def colour(tags: Map[String, String], keys: String*): LinearColor | Null =
    keys.iterator.flatMap(tags.get).map(value => colourOf(value.takeWhile(_ != ';').trim.nn.toLowerCase.nn.replaceAll("[ _-]", "").nn)).find(_ != null).orNull

  private def colourOf(value: String): LinearColor | Null = value match {
    case s"#$digits" if digits.length == 6 && digits.forall(isHex) => ofBytes(Integer.parseInt(digits, 16))
    case s"#$digits" if digits.length == 3 && digits.forall(isHex) => ofBytes(Integer.parseInt(digits.flatMap(c => s"$c$c"), 16))
    case name => names.get(name.replace("grey", "gray").nn).map(ofBytes).orNull
  }

  private def isHex(c: Char): Boolean = Character.digit(c, 16) >= 0

  private def ofBytes(rgb: Int): LinearColor = LinearColor.ofSrgb((rgb >> 16 & 255) / 255.0, (rgb >> 8 & 255) / 255.0, (rgb & 255) / 255.0)

  // those with a material for a name are of our own choice, `red`, `green` and `blue` are what a mapper sees and not a lamp
  private val names: Map[String, Int] = Map(
    "white" -> 0xf2f0ea, "black" -> 0x222222, "gray" -> 0x808080, "darkgray" -> 0x6a6a6a, "lightgray" -> 0xc8c8c8, "dimgray" -> 0x696969, "silver" -> 0xc0c0c0, "slategray" -> 0x708090, "darkslategray" -> 0x3f5050,
    "red" -> 0xa8402e, "darkred" -> 0x7a2a20, "firebrick" -> 0x9c3a2c, "brown" -> 0x7d5038, "saddlebrown" -> 0x7a4a28, "sienna" -> 0x985030, "maroon" -> 0x6a2a26, "chocolate" -> 0xa8602c, "terracotta" -> 0xb0604a, "brick" -> 0x9a4a38,
    "orange" -> 0xd08a48, "darkorange" -> 0xc07838, "salmon" -> 0xe09a80, "lightsalmon" -> 0xe8a888, "coral" -> 0xd88060, "pink" -> 0xe8b8b4, "lightpink" -> 0xecc4bc, "peachpuff" -> 0xf0d0b0, "peru" -> 0xc08850,
    "yellow" -> 0xe4c878, "lightyellow" -> 0xf2ebc0, "gold" -> 0xc8a040, "khaki" -> 0xd8cc90, "wheat" -> 0xecd8ac, "cream" -> 0xf2e8cc, "beige" -> 0xe8e0c8, "ivory" -> 0xf4f0e0, "bisque" -> 0xf0dcc0, "tan" -> 0xc8ac88, "burlywood" -> 0xd4b48c,
    "sand" -> 0xd8c49c, "sandybrown" -> 0xdca070, "cornsilk" -> 0xf4ecd0, "linen" -> 0xf0e6da, "antiquewhite" -> 0xf0e4d0, "whitesmoke" -> 0xf0f0ee, "navajowhite" -> 0xf0d8ac, "moccasin" -> 0xf0dcb4, "lemonchiffon" -> 0xf4eec8, "goldenrod" -> 0xc89c40, "darkgoldenrod" -> 0xb8860b,
    "green" -> 0x5c7a50, "darkgreen" -> 0x38503a, "lightgreen" -> 0xa8c8a0, "palegreen" -> 0xb0cca8, "olive" -> 0x78783c, "darkolivegreen" -> 0x586038, "copper" -> 0x7eb09c, "bronze" -> 0x8a7048,
    "blue" -> 0x5878a0, "lightblue" -> 0xb0c8d4, "darkblue" -> 0x303c60, "navy" -> 0x2c3454, "steelblue" -> 0x5880a0, "skyblue" -> 0x98bcd0, "purple" -> 0x70507a, "violet" -> 0xb090b8, "turquoise" -> 0x68b0a8, "teal" -> 0x387878)
}
