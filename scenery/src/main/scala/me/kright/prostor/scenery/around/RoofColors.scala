package me.kright.prostor.scenery.around

import me.kright.prostor.model.{LinearColor, WorldCell}
import me.kright.prostor.region.*
import me.kright.prostor.scenery.RoofStuff
import me.kright.prostor.scenery.houses.WallCustom

import scala.collection.immutable.ArraySeq

/** Of roofs so far away that they are a spot of a picture: as they are usual in a land. */
final class RoofColors(ofHouses: ArraySeq[LinearColor]) {
  def of(x: Double, z: Double): LinearColor = one(ofHouses, x, z)

  /** of a hall or a block of flats */
  def ofWide(x: Double, z: Double): LinearColor = one(RoofColors.flat, x, z)

  private def one(among: ArraySeq[LinearColor], x: Double, z: Double): LinearColor =
    among((LandParcels.share(LandParcels.hash(Math.floor(x / 15).toInt, Math.floor(z / 15).toInt), 6) * among.length).toInt)
}


object RoofColors {
  private val flat = ArraySeq(RoofStuff.Gravel.color, RoofStuff.Gravel.color, RoofStuff.Concrete.color, RoofStuff.Metal.color)

  def at(square: WorldCell, region: Region): RoofColors = {
    val middle = region.middle
    val place = if (middle == null) null else new GeoFrame(middle).toEarth(GroundPoint(square.middleX, square.middleZ))
    val material = RoofCustom.at(place).alone.material
    new RoofColors(material match {
      case RoofMaterial.Tiles => WallCustom.at(place).tiles
      case RoofMaterial.Concrete => ArraySeq(RoofStuff.Concrete.color, RoofStuff.Concrete.color, RoofStuff.Gravel.color)
      case other => ArraySeq(RoofStuff.of(other).color)
    })
  }
}
