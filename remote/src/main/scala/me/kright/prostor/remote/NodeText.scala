package me.kright.prostor.remote

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.scene.SceneNode

import java.math.{BigDecimal, MathContext}

/** nodes and numbers for who reads */
private[remote] object NodeText {
  /** five digits, never by a power of ten */
  def number(value: Double): String = {
    if (java.lang.Double.isFinite(value)) BigDecimal.valueOf(value).round(new MathContext(5)).stripTrailingZeros.toPlainString.nn else value.toString
  }

  /** to a millimetre */
  def of(place: Pga3dPoint): String =
    Array(place.x, place.y, place.z).map(value => BigDecimal.valueOf(value).setScale(3, java.math.RoundingMode.HALF_UP).stripTrailingZeros.toPlainString).mkString(" ")

  /** a line without its children */
  def of(node: SceneNode, below: Int): String = {
    val stands = if (node.standCount > 1 && node.parent == null) s", at ${node.standCount} places, the first" else ""
    val scale = node.inWorld().scale
    val size = if (scale == 1) "" else s", scale ${number(scale)}"
    val parts = if (node.parts.isEmpty) "" else s", ${counted(node.parts.length, "part")}"
    val inside = if (below == 0) "" else s", ${counted(below, "node")} below"
    s"$node$stands at ${of(node.inWorld().pose.origin)}$size$parts$inside${if (node.isSeen) "" else ", HIDDEN"}"
  }

  def counted(count: Int, what: String): String = if (count == 1) s"1 $what" else s"$count ${what}s"
}
