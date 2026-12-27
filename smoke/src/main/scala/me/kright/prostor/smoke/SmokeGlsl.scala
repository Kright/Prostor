package me.kright.prostor.smoke

import me.kright.prostor.view.{EnvironmentGlsl, ViewGlsl}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** The shaders of smoke. */
object SmokeGlsl {
  /** the detail of a puff */
  val noise: GlslPiece = piece("smoke_noise", ArraySeq.empty)
  private[smoke] val noiseTable: GlslPiece = shader("smoke_noise.comp", group = (8, 8, 1), GpuStruct[SmokeNoisePush], noise, ViewGlsl.table)

  /** where no smoke gets in */
  private val cabin: GlslPiece = piece("smoke_cabin", ArraySeq(GpuStruct[SmokeCabin]))
  /** cells of the world: where they are and how they are read */
  private[smoke] val grid: GlslPiece = piece("smoke_grid", ArraySeq(GpuStruct[SmokeCells]), SmokeNumbers.glsl, ViewGlsl.table)
  private[smoke] val density: GlslPiece = shader("smoke_density.comp", group = (4, 4, 4), GpuStruct[SmokeDensityPush], grid, cabin, SmokeNumbers.glsl, ViewGlsl.table)

  /** the colour of smoke */
  private val hue: GlslPiece = piece("smoke_hue", ArraySeq.empty, SmokeNumbers.glsl)
  private val scatter: GlslPiece = piece("smoke_scatter", ArraySeq.empty)
  private[smoke] val ways: GlslPiece = shader("smoke_ways.comp", group = (8, 8, 1), GpuStruct[SmokeWaysPush], grid, ViewGlsl.eyeSlices, ViewGlsl.table)
  private[smoke] def columns(below: GlslPiece, isFar: Boolean): GlslPiece = {
    shader("smoke_columns.comp", group = (8, 8, 1), GpuStruct[SmokeColumnsPush], below, reach(isFar), grid, ViewGlsl.eyeSlices, cabin, hue, scatter, noise, SmokeNumbers.glsl, ViewGlsl.places, ViewGlsl.table)
  }
  private val seen: GlslPiece = piece("smoke_seen", ArraySeq(GpuStruct[SmokeSeen]), ViewGlsl.eyeSlices, hue, scatter, grid, SmokeNumbers.glsl, ViewGlsl.table)

  /** all that fill the tables, over an environment without smoke
   *
   * @param lamps as in [[Smoke]] */
  def shaders(below: GlslPiece, lamps: GlslPiece = EnvironmentGlsl.noLamps): ArraySeq[GlslPiece] = {
    ArraySeq(noiseTable, density, ways) ++ ArraySeq(false, true).flatMap(isFar => ArraySeq(light(below, lamps, isFar), columns(below, isFar)))
  }

  private[smoke] def light(below: GlslPiece, lamps: GlslPiece, isFar: Boolean): GlslPiece = {
    shader("smoke_light.comp", group = (4, 4, 4), GpuStruct[SmokeLightPush], below, reach(isFar), lamps, grid, hue, scatter, SmokeNumbers.glsl, ViewGlsl.table)
  }

  private def reach(isFar: Boolean): GlslPiece = {
    new GlslPiece(if (isFar) "smoke_far" else "smoke_near", ArraySeq.empty, s"// gives: const bool smokeIsFar\nconst bool smokeIsFar = $isFar;\n")
  }

  /** the functions of an environment with smoke in the air of another one */
  def environment(below: GlslPiece): GlslPiece = piece("smoke_environment", ArraySeq.empty, EnvironmentGlsl.renamed(below, "below") :+ seen*)

  private def piece(name: String, structs: ArraySeq[GpuStruct[?]], uses: GlslPiece*): GlslPiece = {
    new GlslPiece(name, structs, GlslPiece.resource(SmokeGlsl.getClass, s"$name.glsl"), uses*)
  }

  private def shader(name: String, group: (Int, Int, Int), push: GpuStruct[?], uses: GlslPiece*): GlslPiece = {
    val declared = new GlslPiece(s"${name.stripSuffix(".comp")}_push", ArraySeq(push),
      s"""// gives: ${push.kind.glsl} push
         |layout(local_size_x = ${group._1}, local_size_y = ${group._2}, local_size_z = ${group._3}) in;
         |layout(push_constant) uniform Push { ${push.kind.glsl} push; };
         |""".stripMargin)
    piece(name, ArraySeq.empty, uses :+ declared*)
  }
}
