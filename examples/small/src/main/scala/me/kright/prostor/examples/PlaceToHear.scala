package me.kright.prostor.examples

import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** Where one stands at the origin, looking along +z, and a car drives by from the left to the right and back, or where one rides in it, from the left to the right again and again.
 *
 * @param carZ     metres ahead that it drives
 * @param hasLorry one drives the other way, between
 * @param solids   the picture, and the walls as they are heard */
final class PlaceToHear(val name: String, val words: String, val carZ: Double, val hasLorry: Boolean, solids: ArraySeq[MeshPart], val isRidden: Boolean = false) {
  /** of the way of the car, metres */
  val halfWay: Double = if (isRidden) 125 else 55

  val model: Model = new Model(Node(name, parts = solids))
}


object PlaceToHear {
  // an acoustic material goes by a word in the name
  private val asphalt = Material("asphalt", baseColor = LinearColor(0.06, 0.06, 0.06), roughness = 0.9)
  private val grass = Material("grass", baseColor = LinearColor(0.08, 0.16, 0.03), roughness = 0.9)
  private val brick = Material("brick", baseColor = LinearColor(0.4, 0.17, 0.1), roughness = 0.8)
  private val concrete = Material("concrete", baseColor = LinearColor(0.35, 0.35, 0.33), roughness = 0.8)

  /** nothing but the ground, which throws nothing back that an ear would tell from the sound itself */
  def field(using Arena): PlaceToHear = new PlaceToHear("field", "nothing stands here, so walls or none is the same", carZ = 6, hasLorry = false, solids = ground(grass) ++ road(z = 6))

  def street(using Arena): PlaceToHear = {
    val houses = for (i <- ArraySeq.range(-4, 5); (from, to) <- ArraySeq((-14.0, -4.0), (12.0, 22.0)))
      yield MeshPart(SolidMesh.box("house", i * 18 - 7, 0, from, i * 18 + 7, 9 + Math.floorMod(i * 5, 4), to), brick)
    new PlaceToHear("street", "two rows of houses throw each knock to and fro", carZ = 4, hasLorry = false, solids = ground(asphalt) ++ houses)
  }

  def tunnel(using Arena): PlaceToHear = new PlaceToHear("tunnel", "140 m of concrete, open at both ends", carZ = 4, hasLorry = false, solids = ground(asphalt) ++ ArraySeq(
    MeshPart(SolidMesh.box("behind", -70, 0, -4, 70, 6, -3), concrete),
    MeshPart(SolidMesh.box("ahead", -70, 0, 9, 70, 6, 10), concrete),
    MeshPart(SolidMesh.box("roof", -70, 6, -4, 70, 7, 10), concrete)))

  def house(using Arena): PlaceToHear = new PlaceToHear("house", "you stand before a house: the car goes behind it, the lorry between you and the knocks", carZ = 22, hasLorry = true,
    solids = ground(grass) ++ road(z = 22) ++ road(z = 5) :+ MeshPart(SolidMesh.box("wall", -10, 0, 10, 6, 7, 17), brick))

  /** walls stand 2 m from the middle of the car, on its left side */
  def ride(using Arena): PlaceToHear = {
    val posts = for (i <- ArraySeq.range(0, 10)) yield wayside(30 - i * 10.0, 30.4 - i * 10)
    new PlaceToHear("ride", "you ride at 100 km/h: a wall with a gap, posts ten metres apart, a wall again", carZ = 4, hasLorry = false, isRidden = true,
      solids = ground(grass) ++ road(z = 4) ++ posts ++ ArraySeq(wayside(83, 110), wayside(40, 77), wayside(-115, -70)))
  }

  def all(using Arena): ArraySeq[PlaceToHear] = ArraySeq(field, street, tunnel, house, ride)

  private def wayside(from: Double, to: Double)(using Arena): MeshPart = MeshPart(SolidMesh.box("wayside", from, 0, 6, to, 2, 6.3), concrete)

  private def ground(material: Material)(using Arena): ArraySeq[MeshPart] = ArraySeq(MeshPart(SolidMesh.box("ground", -300, -1, -300, 300, 0, 300), material))

  private def road(z: Double)(using Arena): ArraySeq[MeshPart] = ArraySeq(MeshPart(SolidMesh.box("road", -300, -0.1, z - 2, 300, 0.02, z + 2), asphalt))
}
