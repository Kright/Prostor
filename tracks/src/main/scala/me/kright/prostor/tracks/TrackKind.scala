package me.kright.prostor.tracks

import me.kright.prostor.model.{LinearColor, Material, MaterialState}

/** What a track looks like: numbers and a picture.
 *
 * @param material a `MaterialState.Marking`. Its `opacity` is that of a track of the strength 1, its picture goes with u from the left edge to the right one and with v along the track.
 *                 Strips over each other come to its colour and never go beyond
 * @param pictureMetres of a track that one height of the picture covers
 * @param seconds  until nothing is left of it: a wet track dries; infinite for one that stays while there is room */
final case class TrackKind(material: Material, pictureMetres: Double = 4, seconds: Double = Double.PositiveInfinity) derives CanEqual {
  require(material.state match {
    case MaterialState.Marking(_) => true
    case _ => false
  }, s"the material '${material.name}' of a track is ${material.state}, it has to be a `MaterialState.Marking`")
  require(pictureMetres > 0 && seconds > 0, s"a picture of $pictureMetres metres, a track that lasts $seconds seconds")
}


object TrackKind {
  /** over the paint of a road */
  private val layer = MaterialState.Marking(layer = 4)

  /** Black rubber on asphalt: with the ribs of the tread, streaks along the slide, and holes where the grain of the road is deep. Smoother than the road, so it shines against a low sun. */
  lazy val rubber: TrackKind = TrackKind(Material("rubber", layer, baseColor = LinearColor(0.014, 0.014, 0.015), opacity = 0.95, roughness = 0.75, baseColorMap = TrackPicture.rubber))

  /** Dust and sand carried onto a road, or a dry one pressed. */
  lazy val dust: TrackKind = TrackKind(Material("dust", layer, baseColor = LinearColor(0.32, 0.25, 0.17), opacity = 0.6, roughness = 0.95, diffuseRoughness = 0.9, baseColorMap = TrackPicture.dust))

  /** The water that wet tyres leave on a dry road: darker, smooth, and dry in a minute. */
  lazy val wet: TrackKind = TrackKind(Material("wet", layer, baseColor = LinearColor(0.02, 0.02, 0.02), opacity = 0.65, roughness = 0.35, baseColorMap = TrackPicture.wet), seconds = 60)
}
