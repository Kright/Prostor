package me.kright.prostor.sky

import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** The shaders of the sky. */
object SkyGlsl {
  /** a ray through the air of a planet: heights, distances, what is lost and what is scattered */
  val air: GlslPiece = piece("air", ArraySeq(GpuStruct[SkyPlanet]))
  private val airTables = piece("air_tables", ArraySeq.empty, air, SkyNumbers.glsl, ViewGlsl.table)
  private val airBend = piece("air_bend", ArraySeq(GpuStruct[AirBend]))
  private val march = piece("march", ArraySeq(GpuStruct[SkyEye]), airTables)
  private val eyeTables = piece("eye_tables", ArraySeq(GpuStruct[SkyEye]), airTables, SkyNumbers.glsl)

  /** the functions of the environment */
  val sky: GlslPiece = piece("sky", ArraySeq(GpuStruct[SkyData]), eyeTables, airBend, SkyNumbers.glsl, ViewGlsl.places)

  val transmittance: GlslPiece = shader("transmittance.comp", GpuStruct[TransmittancePush], airTables, SkyNumbers.glsl)
  val scattered: GlslPiece = shader("scattered.comp", GpuStruct[ScatteredPush], airTables, SkyNumbers.glsl)
  val groundLight: GlslPiece = shader("ground_light.comp", GpuStruct[GroundLightPush], march, SkyNumbers.glsl)
  val seen: GlslPiece = shader("seen.comp", GpuStruct[SeenPush], march, eyeTables, SkyNumbers.glsl)
  val aerial: GlslPiece = shader("aerial.comp", GpuStruct[AerialPush], march, eyeTables, SkyNumbers.glsl)
  val mirrored: GlslPiece = shader("mirrored.comp", GpuStruct[MirroredPush], eyeTables, SkyNumbers.glsl)
  val illuminance: GlslPiece = shader("illuminance.comp", GpuStruct[IlluminancePush], eyeTables, SkyNumbers.glsl)

  /** how the air makes the light of a star swing */
  val starTwinkle: GlslPiece = piece("star_twinkle", ArraySeq.empty, airBend)
  private val starPointsPush = new GlslPiece("star_points_push", ArraySeq(GpuStruct[StarPointsPush]),
    "// gives: StarPointsPush push\nlayout(push_constant) uniform Push { StarPointsPush push; };")

  /** @param environment the functions of an `Environment` */
  private[sky] def starsVertex(environment: GlslPiece): GlslPiece =
    piece("star_points.vert", ArraySeq.empty, starPointsPush, airBend, starTwinkle, ViewGlsl.views, ViewGlsl.points, ViewGlsl.places, ViewGlsl.light, environment)

  /** how a [[StarPoints]] draws
   *
   * @param environment the functions of an `Environment` */
  def starPoints(environment: GlslPiece): ArraySeq[GlslPiece] = ArraySeq(starsVertex(environment), ViewGlsl.pointLightFragment)

  /** all that fill the tables; [[sky]] stands on what they do */
  val shaders: ArraySeq[GlslPiece] = ArraySeq(transmittance, scattered, groundLight, seen, aerial, mirrored, illuminance)

  private[sky] def piece(name: String, structs: ArraySeq[GpuStruct[?]], uses: GlslPiece*): GlslPiece = {
    new GlslPiece(name, structs, GlslPiece.resource(SkyGlsl.getClass, s"$name.glsl"), uses*)
  }

  /** 8 x 8 texels in a group */
  private[sky] def shader(name: String, push: GpuStruct[?], uses: GlslPiece*): GlslPiece = {
    val declared = new GlslPiece(s"${name.stripSuffix(".comp")}_push", ArraySeq(push),
      s"""// gives: ${push.kind.glsl} push
         |layout(local_size_x = 8, local_size_y = 8) in;
         |layout(push_constant) uniform Push { ${push.kind.glsl} push; };
         |""".stripMargin)
    piece(name, ArraySeq.empty, uses :+ declared*)
  }
}
