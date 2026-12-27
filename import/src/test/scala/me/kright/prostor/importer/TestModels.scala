package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

object TestModels {
  def texture(image: Image): Texture = Texture(image, Wrap.Repeat, Wrap.Clamp, smooth = true)

  def resource(name: String): Texture = texture(TestImages.encoded(s"images/$name"))

  def ground(minX: Double)(using Arena): Mesh =
    MeshShapes.terrain(cells = 30, minX, minZ = 0, side = 2, MeshShapes.noisy)

  /** every use of an image, one normal map under two factors of roughness, parts that touch, a mesh in several parts */
  def varied(using Arena): Model = {
    val photograph = resource("photograph.jpg")
    val normals = resource("normals.jpg")
    val wall = Material("wall", roughness = 0.7, baseColorMap = photograph, normalMap = normals, normalScale = 0.8, surfaceMap = photograph,
      occlusionMap = resource("gray.jpg"), occlusionStrength = 0.5, emissionMap = photograph)
    val leaves = Material("leaves", MaterialState.CutOut(0.5), baseColorMap = resource("rgba8.png"))
    val own = Material("own", MaterialState.Blended, slot = MaterialSlot("paint", Map("gloss" -> 0.5), Map(
      "flakes" -> SlotMap(photograph, MapRole.Color), "bumps" -> SlotMap(normals, MapRole.Normal), "mask" -> SlotMap(photograph, MapRole.Data))))

    val left = ground(minX = 0)
    val right = ground(minX = 2)
    val copies = FlatArray.from(Array.tabulate(3)(i => Placement(Pga3dMotor.id, scale = 1.0 + i)))
    val stones = Node("stones", Placement(Pga3dMotor.id, scale = 0.5), ArraySeq(MeshPart(right, wall.copy(name = "worn wall", roughness = 0.9))),
      children = ArraySeq.empty, copies)
    val hull = Node("hull", Placement.id, ArraySeq(MeshPart(left, own), MeshPart(ground(minX = 0), own, MeshUse.Collision)), ArraySeq(stones))
    val root = Node("varied.glb", Placement.id, ArraySeq(MeshPart(left, wall), MeshPart(right, leaves)), ArraySeq(hull))
    new Model(root, ArraySeq("a note of the reader"))
  }

  def oneMaterial(material: Material)(using Arena): Model =
    Model(ground(minX = 0), material)
}
