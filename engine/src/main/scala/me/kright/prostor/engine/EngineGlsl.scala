package me.kright.prostor.engine

import me.kright.prostor.view.{LinesGlsl, PlainEnvironment}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.light.{LampLighting, LightGlsl}
import me.kright.prostor.tone.ToneGlsl
import me.kright.prostor.raytracing.{RayReflections, RaysGlsl}
import me.kright.prostor.scene.{SceneGlsl, SkyReflections}
import me.kright.prostor.sky.{CloudGlsl, SkyGlsl}
import me.kright.prostor.smoke.SmokeGlsl
import me.kright.prostor.text.TextGlsl

import scala.collection.immutable.ArraySeq

/** What the shaders of the engine are put together from, by name: `println(EngineGlsl("lit").text)` shows what a text of one's own in its place may
 * begin from. */
object EngineGlsl {
  /** whole ones, with all skies and with smoke in two of them, lit by lamps and not, that mirror the sky or by rays the world */
  val shaders: ArraySeq[GlslPiece] = {
    val skies = ArraySeq(PlainEnvironment.glsl, SkyGlsl.sky, CloudGlsl.sky, SmokeGlsl.environment(SkyGlsl.sky), SmokeGlsl.environment(CloudGlsl.sky))
    val ofScenes = for (sky <- skies; reflections <- ArraySeq(SkyReflections, RayReflections)) yield {
      SceneGlsl.shaders(sky, LampLighting, reflections)
    }
    ofScenes.flatten ++ RaysGlsl.shaders ++
      LightGlsl.shaders(PlainEnvironment.glsl) ++ SkyGlsl.shaders ++ SkyGlsl.starPoints(PlainEnvironment.glsl) ++ CloudGlsl.shaders ++ SmokeGlsl.shaders(SkyGlsl.sky) ++ SmokeGlsl.shaders(SkyGlsl.sky, LightGlsl.airLight) ++
      ToneGlsl.shaders ++ LinesGlsl.shaders ++ TextGlsl.shaders :+ FloorGridGlsl.fragment
  }

  /** each once, by the alphabet */
  val pieces: ArraySeq[GlslPiece] = shaders.flatMap(_.pieces).distinctBy(_.name).sortBy(_.name)

  def apply(name: String): GlslPiece = pieces.find(_.name == name).getOrElse(throw new IllegalArgumentException(
    s"the engine has no piece of GLSL named `$name`, there are ${pieces.map(_.name).mkString(", ")}"))
}
