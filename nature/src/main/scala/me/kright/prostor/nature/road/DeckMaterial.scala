package me.kright.prostor.nature.road

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.*
import me.kright.prostor.nature.NatureGlsl
import me.kright.prostor.scene.MaterialType

import scala.collection.immutable.ArraySeq

/** how decks, borders and piers are drawn */
private[nature] object DeckMaterial {
  val materialType: MaterialType[DeckOwn] =
    MaterialType("road_deck", GlslPiece.resource(NatureGlsl.getClass, "deck_surface.glsl"), uses = ArraySeq(NatureGlsl.kinds, NatureGlsl.pictures, NatureGlsl.asphalt)) { (slot, maps) =>
      def color(name: String): LinearColor = LinearColor(slot.numbers(s"$name r"), slot.numbers(s"$name g"), slot.numbers(s"$name b"))

      DeckOwn(color("asphalt"), slot.numbers("kind").toInt, color("concrete"), slot.numbers("half width").toFloat, color("wood"), maps("soil"), maps("rock"), maps("noise"))
    }

  /** @param base what a ray and a coarse picture see of it */
  def make(name: String, kind: DeckKind, halfWidth: Double, base: LinearColor, colors: Map[String, LinearColor], maps: Map[String, SlotMap]): Material = {
    val numbers = colors.flatMap((of, color) => Seq(s"$of r" -> color.r, s"$of g" -> color.g, s"$of b" -> color.b))
    Material(name, baseColor = base, roughness = 0.9, diffuseRoughness = 0.9, slot = MaterialSlot("road_deck", numbers ++ Map("kind" -> kind.code.toDouble, "half width" -> halfWidth), maps))
  }
}
