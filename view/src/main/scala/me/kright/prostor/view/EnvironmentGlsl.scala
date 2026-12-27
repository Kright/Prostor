package me.kright.prostor.view

import me.kright.prostor.glsl.GlslPiece

import scala.collection.immutable.ArraySeq

/** For who writes an [[Environment]], or a pass under one. */
object EnvironmentGlsl {
  /** The functions of the air where there is none, for the end of the text of an environment: `airShare`, `sunThrough`, `starShare`. */
  val clearAir: String =
    """vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added) {
      |  added = vec3(0.0);
      |  return vec3(1.0);
      |}
      |
      |float sunThrough(uvec2 data, vec3 place) {
      |  return 1.0;
      |}
      |
      |vec3 starShare(uvec2 data, vec3 from, vec3 direction) {
      |  return vec3(1.0);
      |}
      |""".stripMargin

  /** What lamps give to the air, and what things take from it there, asked by who draws what stands in the air. Here there are neither; `LightGlsl.airLight` of `prostor-light`
   * gives them, or a piece of your own with the same functions. `light` is what [[Environment.drawLit]] was given, a place is in metres from the origin of the frame. */
  val noLamps: GlslPiece = new GlslPiece("no_lamps", ArraySeq.empty,
    """// gives: int airLampCount(uvec2 light, vec3 place); vec3 airLamp(uvec2 light, vec3 place, int i, float cell, out vec3 towards, out float metres)
      |// gives: float airSunShare(uvec2 light, vec3 place, vec3 towards, float cell)
      |
      |// how many lamps may shine into a place
      |int airLampCount(uvec2 light, vec3 place) { return 0; }
      |
      |// lux of lamp i of them on what faces it, less what things hide, the mean over a cube with a side of `cell`; towards: a unit vector to the lamp, `metres` away
      |vec3 airLamp(uvec2 light, vec3 place, int i, float cell, out vec3 towards, out float metres) {
      |  towards = vec3(0.0, 1.0, 0.0);
      |  metres = 0.0;
      |  return vec3(0.0);
      |}
      |
      |// the share of the first of `lights` of the sky, which is `towards`, that things let through to such a cube
      |float airSunShare(uvec2 light, vec3 place, vec3 towards, float cell) { return 1.0; }
      |""".stripMargin)

  private val functions = ArraySeq("airShare", "skyBehind", "skyIlluminance", "skyRadiance", "starShare", "sunThrough")

  /** what a pass of solid things calls last, before `toFrame`: `nits` of a place, less what the air takes, and what it adds */
  def throughAir(environment: GlslPiece): GlslPiece = new GlslPiece("through_air", ArraySeq.empty,
    """// gives: vec3 throughAir(uvec2 data, vec3 nits, vec3 from, vec3 to)
      |// takes: environment
      |vec3 throughAir(uvec2 data, vec3 nits, vec3 from, vec3 to) {
      |  vec3 added;
      |  vec3 share = airShare(data, from, to, added);
      |  return nits * share + added;
      |}
      |""".stripMargin, environment)

  /** For one that stands on another and gives functions of the same names: the pieces of that other with its functions renamed, `veiled_skyRadiance`
   * with the prefix `veiled`, which has to be another for each of a stack: `below` is that of smoke, `clear` of clouds. Its text stays as it is, so another one may be put in place of it. What it stands on comes before: there may be an environment that is renamed too. */
  def renamed(environment: GlslPiece, prefix: String): ArraySeq[GlslPiece] = ArraySeq(
    new GlslPiece(s"${prefix}_begins", ArraySeq.empty, functions.map(name => s"#define $name ${prefix}_$name\n").mkString, environment.uses*),
    environment,
    new GlslPiece(s"${prefix}_ends", ArraySeq.empty, functions.map(name => s"#undef $name\n").mkString))
}
