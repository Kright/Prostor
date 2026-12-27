package me.kright.prostor.engine

import me.kright.prostor.glsl.GlslPiece

import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

/** What the head of each piece says is so. */
class EngineGlslSuite extends AnyFunSuite {
  private val names = EngineGlsl.shaders.flatMap(_.pieces).distinct.map(piece => piece -> new GlslNames(piece.text)).toMap

  /** what of a piece the pieces after it use, over all shaders */
  private val usedBy: ArraySeq[(from: GlslPiece, by: GlslPiece, used: Set[String])] = {
    val inShaders = for (shader <- EngineGlsl.shaders; (by, i) <- shader.pieces.zipWithIndex; from <- shader.pieces.take(i)) yield {
      (from = from, by = by, used = names(by).asksFor(names(from)))
    }
    inShaders.filter(_.used.nonEmpty)
  }

  /** a head calls so what is there in several texts */
  private val kinds = Map("plain_environment" -> "environment", "sky" -> "environment", "cloudy_sky" -> "environment", "smoke_environment" -> "environment", "no_lamps" -> "air_light", "smoke_near" -> "smoke_reach", "smoke_far" -> "smoke_reach", "standard" -> "material_type", "unmoved" -> "material_type",
    "lod_by_error" -> "lod_rule", "plain_lighting" -> "lighting", "plain_lens" -> "lighting", "cull_everything" -> "cull_parts", "cull_shown_before" -> "cull_parts", "cull_uncovered_now" -> "cull_parts", "lens_glow" -> "lighting", "sky_reflections" -> "reflections", "ray_reflections" -> "reflections",
    "viewed_out" -> "owned_out", "viewed_out_switching" -> "owned_out", "over_nothing" -> "over", "of_solid" -> "of_thin", "over_solid" -> "over", "rays_none" -> "rays_viewed", "light_read" -> "lighting", "view_unlit" -> "lighting", "triangle_unknown" -> "triangle_pixels")
  /** `surface_light` calls so what they are to a scene, others by their names */
  private val lighting = Set("sun_shadow", "lamp_light")

  /** those that only rename what is in others have no head */
  private def isRenaming(piece: GlslPiece): Boolean = piece.text.linesIterator.forall(_.startsWith("#"))

  for (piece <- EngineGlsl.pieces if !isRenaming(piece)) {
    test(s"${piece.name}: its head has all that others take from it, as it is declared, and whom it takes from itself") {
      val lines = piece.text.linesIterator.takeWhile(line => line.startsWith("// gives: ") || line.startsWith("// takes: ")).to(ArraySeq)
      val given_ = piece.gives
      assert(given_.nonEmpty && lines.count(_.startsWith("// gives: ")) == piece.text.linesIterator.count(_.contains("// gives:")))

      val declared = names(piece).declarations
      for (declaration <- given_) assert(declared.contains(declaration), s"\n${declared.mkString("\n")}")
      val used = usedBy.filter(_.from.name == piece.name).flatMap(_.used).distinct
      for (name <- used) assert(given_.exists(declaration => GlslNames.nameOf(declaration) == name))

      val taken = usedBy.filter(_.by.name == piece.name).map(_.from.name).map(name => if (piece.name == "surface_light" && lighting(name)) "lighting" else kinds.getOrElse(name, name.stripSuffix("_switching")))
      val told = lines.filter(_.startsWith("// takes: ")).flatMap(_.stripPrefix("// takes: ").split(", "))
      assert(told == taken.distinct.sorted)
    }
  }

  test("a name is that of one text: a replacement would stand for all of them") {
    for ((name, same) <- EngineGlsl.shaders.flatMap(_.pieces).groupBy(_.name)) assert(same.map(_.text).distinct.size == 1, name)
  }

  test("a piece is found by its name, and who asks for another is told which there are") {
    assert(EngineGlsl("lit").text.contains("Lit lit(Surface s, SurfacePoint at) {"))
    val message = intercept[IllegalArgumentException](EngineGlsl("litt")).getMessage.nn
    assert(message.startsWith("the engine has no piece of GLSL named `litt`, there are aerial.comp, ") && message.contains(" lit, "))
  }
}
