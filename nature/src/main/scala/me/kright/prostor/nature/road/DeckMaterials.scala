package me.kright.prostor.nature.road

import me.kright.prostor.model.*
import me.kright.prostor.nature.{GroundLook, GroundPictures, Road}

/** of all bridges of a land, with the pictures and the asphalt of its ground */
private[nature] final class DeckMaterials(look: GroundLook, pictures: GroundPictures) {
  private val maps = Map("soil" -> pictures.soil, "rock" -> pictures.rock, "noise" -> pictures.noise).map((name, picture) => name -> SlotMap(picture, MapRole.Data))
  private val colors = Map("asphalt" -> look.asphalt, "concrete" -> LinearColor(0.30, 0.29, 0.27), "wood" -> LinearColor(0.17, 0.12, 0.075))

  val concrete: Material = DeckMaterial.make("concrete", DeckKind.Concrete, halfWidth = 0, colors("concrete"), colors, maps)
  val steel: Material = Material("steel", baseColor = LinearColor(0.42, 0.43, 0.44), roughness = 0.5, metallic = 0.8)
  /** of the plate over a joint, dark with dirt and tyres */
  val worn: Material = Material("worn steel", baseColor = LinearColor(0.035, 0.034, 0.033), roughness = 0.55)

  def ofDeck(road: Road): Material = {
    val kind = DeckKind.of(road)
    DeckMaterial.make("deck", kind, road.width / 2, colors(if (kind == DeckKind.Boards) "wood" else "asphalt"), colors, maps)
  }
}
