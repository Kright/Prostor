package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.importer.leaves.StretchedPixels

import java.util.Arrays
import scala.collection.immutable.ArraySeq

/**
 * Occlusion in red, roughness in green, metallic in blue, out of the maps a material has; the larger gives the size, the
 * normal map only if it is alone.
 *
 * @param surface         roughness in green and metallic in blue, as in glTF; both are 1 without it
 * @param roughnessFactor multiplies the roughness; it is in the texels after that
 * @param occlusion       in red; 1 without it
 * @param normals         of the normal map of the material: they widen the roughness
 */
final class SurfaceMips(surface: Pixels | Null, roughnessFactor: Double, occlusion: Pixels | Null, occlusionStrength: Double,
                        normals: NormalVariance | Null) extends MipSource {
  require(surface != null || occlusion != null || normals != null, "there is no map to make a surface map of")

  require(roughnessFactor >= 0 && roughnessFactor <= 1, s"the roughness factor is $roughnessFactor, not from 0 to 1")
  require(occlusionStrength >= 0 && occlusionStrength <= 1, s"the strength of occlusion is $occlusionStrength, not from 0 to 1")

  private val maps = ArraySeq(surface, occlusion).collect { case map: Pixels => map }

  val width: Int = if (maps.nonEmpty) maps.map(_.width).max else normals.nn.width
  val height: Int = if (maps.nonEmpty) maps.map(_.height).max else normals.nn.height

  private val texels = new Array[Int](width)
  private val spreads = new Array[Float](width)
  private val surfaceRows = if (surface != null) StretchedPixels(surface, width, height) else null
  private val occlusionRows = if (occlusion != null) StretchedPixels(occlusion, width, height) else null

  def read(y: Int, row: Array[Float]): Unit = {
    if (surfaceRows != null) {
      System.arraycopy(surfaceRows.row(y), 0, row, 0, row.length)
    } else {
      Arrays.fill(row, 1f)
    }
    val factor = roughnessFactor.toFloat
    for (x <- FastRange(width)) {
      row(4 * x) = 1f
      row(4 * x + 1) *= factor
    }
    if (occlusionRows != null) {
      val occluded = occlusionRows.row(y)
      val strength = occlusionStrength.toFloat
      for (x <- FastRange(width)) row(4 * x) = 1f + strength * (occluded(4 * x) - 1f)
    }
  }

  def write(means: Array[Float], levelIndex: Int, level: Pixels, y: Int): Unit = {
    if (normals != null) {
      normals.read(level.width, level.height, y, spreads)
    }
    for (x <- FastRange(level.width)) {
      val roughness = means(4 * x + 1)
      texels(x) = Pixels.pack(
        r = Pixels.toByte(means(4 * x)),
        g = Pixels.toByte(if (spreads(x) > 0f) widened(roughness, spreads(x)) else roughness),
        b = Pixels.toByte(means(4 * x + 2)),
        a = 255)
    }
    level.writeRow(y, texels)
  }

  private def widened(roughness: Float, spread: Float): Float = {
    val square = roughness * roughness
    Math.min(Math.sqrt(Math.sqrt(square * square + spread)).toFloat, 1f)
  }
}
