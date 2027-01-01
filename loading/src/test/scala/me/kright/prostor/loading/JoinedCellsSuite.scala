package me.kright.prostor.loading

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.nio.file.Path
import scala.collection.immutable.ArraySeq

class JoinedCellsSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val cells = ArraySeq(WorldCell(0, 0, 500))

  private def box(name: String): Model = Model(SolidMesh.box("box", -1, 0, -1, 1, 2, 1), Material(name))

  test("parts stand in the order in which their materials come, so squares made together are the same file in each run") {
    val names = ArraySeq.tabulate(40)(i => s"material $i")
    val roots = for (_ <- 0 until 2; name <- names) yield box(name).root
    val joined = JoinedCells.joined("cell", ArraySeq.from(roots), Placement.id)
    assert(joined.parts.map(_.material.name) == names)
  }

  test("a model stands where it was placed, at the middle of its square or not") {
    val places = ArraySeq(Placement.at(250, 0, 250), Placement.at(30, 7, 480))
    val model = JoinedCells.model(cells, from = Placement.at(500, 0, 500))(_ => places.map(place => PartModel(place)(box("box"))))
    val square = model.root.children(0)
    assert(square.name == "0 0" && square.children.map(_.place.pose.origin) == ArraySeq(Pga3dPoint(-250, 0, -250), Pga3dPoint(-470, 7, -20)))
  }

  test("what cannot be joined is refused with the square and what to do, and not lost") {
    for (thing <- ArraySeq(PartFile(Path.of("tree.gltf"), Placement.id), new PartModel(FlatArray.from(ArraySeq(Placement.id, Placement.at(5, 0, 0))))(box("box")))) {
      val why = intercept[IllegalArgumentException](JoinedCells.model(cells, from = Placement.id)(_ => ArraySeq(thing)))
      assert(why.getMessage.nn.contains("0 0") && why.getMessage.nn.contains("PartFile"))
    }
  }
}
