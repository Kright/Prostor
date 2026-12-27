package me.kright.prostor.model

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.util.NoSuchElementException
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

class ModelSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val mesh = TestMeshes.triangle()
  private val paint = Material("paint")
  private val glass = Material("glass", transmission = 1)

  private val car = new Model(
    node("car", parts = ArraySeq(MeshPart(mesh, paint), MeshPart(mesh, glass)), children = ArraySeq(
      node("front", children = ArraySeq(node("wheel"), node("lamp/left"))),
      node("rear", children = ArraySeq(node("wheel"))))),
    notes = ArraySeq("a note"))

  test("a node is found by its name, or by the end of its path when the name repeats") {
    assert(car.node("car") eq car.root)
    assert(car.node("front") eq car.root.children(0))
    assert(car.node("rear/wheel") eq car.root.children(1).children(0))
    assert(car.node("car/rear/wheel") eq car.root.children(1).children(0))
    assert(car.node("lamp/left") eq car.root.children(0).children(1))
  }

  test("the box of a model is around all that is drawn, where its nodes put it, and a point if nothing is") {
    val brick = SolidMesh.box("brick", Pga3dAABB(Pga3dPoint(0, 0, 0), Pga3dPoint(1, 2, 3)))
    val shell = SolidMesh.box("shell", Pga3dAABB(Pga3dPoint(-50, -50, -50), Pga3dPoint(50, 50, 50)))
    val at = Placement(Pga3dTranslator.addVector(Pga3dVector(10, 0, 0)).toMotor, scale = 2)
    val part = MeshPart(brick, paint)
    val twice = new Model(node("pile", parts = ArraySeq(part, MeshPart(shell, paint, MeshUse.Collision)), children = ArraySeq(
      Node("far", at, ArraySeq(part), ArraySeq.empty))), notes = ArraySeq.empty[String])
    assert(twice.box == Pga3dAABB(Pga3dPoint(0, 0, 0), Pga3dPoint(12, 4, 6)))
    assert(new Model(node("empty"), notes = ArraySeq.empty[String]).box.size == Pga3dVector(0, 0, 0))
  }

  test("a whole path finds its node, though the paths of others end with it") {
    val outer = node("box", children = ArraySeq(node("lid"), node("box", children = ArraySeq(node("lid")))))
    val model = new Model(outer, notes = ArraySeq.empty[String])
    assert(model.node("box/lid") eq outer.children(0))
    assert(model.node("box/box/lid") eq outer.children(1).children(0))
    assert(model.node("box") eq outer)
  }

  test("a node that is not found or is one of several gives an error with the names") {
    val absent = intercept[NoSuchElementException](car.node("heel"))
    assert(absent.getMessage == "no node is called 'heel', there are " +
      "car, car/front, car/front/wheel, car/front/lamp/left, car/rear, car/rear/wheel")

    val ambiguous = intercept[NoSuchElementException](car.node("wheel"))
    assert(ambiguous.getMessage == "'wheel' may be car/front/wheel, car/rear/wheel")

    val forest = new Model(node("forest", children = ArraySeq.tabulate(1000)(i => node(s"tree$i"))), notes = ArraySeq.empty[String])
    assert(intercept[NoSuchElementException](forest.node("bush")).getMessage.nn.endsWith("forest/tree48 and 951 more"))
  }

  test("parts are visited in the space of the model, copies one by one, children not repeated with them") {
    val copies = FlatArray.from(Array(moved(100), moved(200)))
    val tree = Node("root", Placement(Pga3dMotor.addVector(Pga3dVector(1, 0, 0)), scale = 2),
      parts = ArraySeq(MeshPart(mesh, paint)),
      children = ArraySeq(Node("child", moved(10), parts = ArraySeq(MeshPart(mesh, glass)), children = ArraySeq.empty)),
      copies = copies)

    val visited = mutable.ArrayBuffer.empty[(String, String, Pga3dPoint, Double)]
    new Model(tree, notes = ArraySeq.empty[String]).visit { (place, node, part) =>
      visited += ((node.name, part.material.name, place(Pga3dPoint.center), place.scale))
    }
    assert(visited.toVector == Vector(
      ("root", "paint", Pga3dPoint(201, 0, 0), 2.0),
      ("root", "paint", Pga3dPoint(401, 0, 0), 2.0),
      ("child", "glass", Pga3dPoint(21, 0, 0), 2.0)))
  }

  test("other materials: each is asked for once, meshes, places, copies, uses and notes stay") {
    val tree = Node("root", moved(3),
      parts = ArraySeq(MeshPart(mesh, paint), MeshPart(mesh, glass, MeshUse.Collision)),
      children = ArraySeq(Node("child", moved(4), ArraySeq(MeshPart(mesh, paint)), children = ArraySeq.empty)),
      copies = FlatArray.from(Array(moved(5))))
    val asked = mutable.ArrayBuffer.empty[String]
    val changed = new Model(tree, notes = ArraySeq("a note")).withMaterials { material =>
      asked += material.name
      material.copy(roughness = 0.1)
    }

    assert(asked.toVector == Vector("paint", "glass"))
    assert(changed.notes == ArraySeq("a note"))
    assert(changed.root.place == tree.place)
    assert(changed.root.copies.nn eq tree.copies.nn)
    assert(changed.root.parts(1).use == MeshUse.Collision)
    assert(changed.root.parts.forall(part => (part.mesh eq mesh) && part.material.roughness == 0.1))
    assert(changed.root.children(0).place == moved(4))
    assert(changed.root.children(0).parts(0).material eq changed.root.parts(0).material)
  }

  private def moved(x: Double): Placement =
    Placement(Pga3dMotor.addVector(Pga3dVector(x, 0, 0)))

  private def node(name: String,
                   parts: ArraySeq[MeshPart] = ArraySeq.empty,
                   children: ArraySeq[Node] = ArraySeq.empty): Node =
    Node(name, Placement.id, parts, children)
}
