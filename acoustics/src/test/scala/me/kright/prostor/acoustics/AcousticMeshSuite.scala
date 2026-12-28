package me.kright.prostor.acoustics

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

class AcousticMeshSuite extends AnyFunSuite {
  private given Arena = Arena.global()

  private val plaster = Material("wall")
  private def cube(size: Double): Mesh = SolidMesh.box("cube", 0, 0, 0, size, size, size)
  private def part(mesh: Mesh, material: Material = plaster, use: MeshUse = MeshUse.Drawn): MeshPart = MeshPart(mesh, material, use)
  private def model(parts: MeshPart*): Model = new Model(Node("town", parts = ArraySeq.from(parts)))

  test("the coarsest version that is off by half a metre at most is taken, by the scale it stands in") {
    val house = Mesh.ofVersions("house", SolidMesh.sphere("fine", 4, rings = 16) -> 0.0, SolidMesh.sphere("middle", 4, rings = 8) -> 0.3, SolidMesh.sphere("coarse", 4, rings = 4) -> 2.0)
    def triangles(scale: Double) = AcousticMesh.of(new Model(Node("town", Placement.at(0, 0, 0, scale = scale), ArraySeq(part(house))))).triangles
    def of(lod: Int) = house.triangles(lod).size
    assert(triangles(1) == of(1) && triangles(3) == of(0) && triangles(0.2) == of(2))
  }

  test("what is smaller than a metre, painted on or dust stops nothing, but a pane of glass does") {
    val made = AcousticMesh.of(model(part(cube(0.9)), part(cube(2)), part(cube(2), Material("line", state = MaterialState.Marking(0))), part(cube(2), Material("dust", state = MaterialState.Blended)),
      part(cube(2), Material("pane", state = MaterialState.Blended, transmission = 0.9)), part(cube(2), use = MeshUse.Collision)))
    assert(made.name == "town" && made.parts.map(_.material) == ArraySeq(AcousticMaterial.plaster, AcousticMaterial.glass))
  }

  test("a node named acoustic, or parts of that use, stand for all that is drawn, however small") {
    val drawn = part(cube(5))
    val byName = new Model(Node("town", parts = ArraySeq(drawn), children = ArraySeq(Node("acoustic", children = ArraySeq(Node("wall", parts = ArraySeq(part(cube(0.5)))))))))
    val byUse = model(drawn, part(cube(0.5), use = MeshUse.Acoustic))
    for (own <- Seq(byName, byUse)) {
      val made = AcousticMesh.of(own)
      assert(made.triangles == 12 && made.parts(0).triangles.iterator.forall(one => Math.max(one.a.x, one.b.x) <= 0.5))
    }
  }

  test("copies stand each at its place") {
    val copies = FlatArray.from(Seq(Placement.at(10, 0, 0), Placement.at(20, 0, 0, scale = 2)))
    val made = AcousticMesh.of(new Model(Node("town", Placement.at(0, 5, 0), ArraySeq(part(cube(2))), copies = copies)))
    val corners = made.parts.map(_.triangles.iterator.flatMap(one => Iterator(one.a, one.b, one.c)).reduce(_ max _))
    assert(corners == ArraySeq(Pga3dPoint(12, 7, 2), Pga3dPoint(24, 9, 4)))
    assert(made.parts.forall(_.edges.size == 18))
  }

  test("materials go by a word in the name, then by their looks, or as a game wants") {
    def of(material: Material) = AcousticMaterial.of(material)
    assert(of(Material("Asphalt_01")) == AcousticMaterial.asphalt && of(Material("wet grass", metallic = 1)) == AcousticMaterial.grass)
    assert(of(Material("a", metallic = 1)) == AcousticMaterial.steel && of(Material("a", transmission = 0.5)) == AcousticMaterial.glass)
    assert(of(Material("a", diffuseTransmission = 0.5)) == AcousticMaterial.foliage && of(Material("a")) == AcousticMaterial.plaster)
    assert(of(Material("Garden_Fence")) == AcousticMaterial.fence && of(Material("wooden fence")) == AcousticMaterial.wood)
    val snowy = AcousticMesh.of(model(part(cube(2))), materialOf = _ => AcousticMaterial.snow)
    assert(snowy.parts(0).material == AcousticMaterial.snow)
    assertThrows[IllegalArgumentException](AcousticMaterial(AcousticBands(0, 0, 1.5), 0, AcousticBands(0, 0, 0)))
  }
}
