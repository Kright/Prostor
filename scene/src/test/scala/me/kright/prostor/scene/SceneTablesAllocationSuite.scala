package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.SceneTables
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class SceneTablesAllocationSuite extends SceneTablesSuite, VulkanAllocationTests {
  private def at(x: Double): Placement = Placement(Pga3dTranslator.addVector(Pga3dVector(x, 1, -x)).toMotor, scale = 1.5)

  for (hasVersions <- ArraySeq(false, true)) deviceTest(
    s"a frame in which a thousand trees and a car with its wheels move allocates nothing once warm, though moves have been refused${if (hasVersions) "; its children are versions" else ""}") {
    withScope { scope =>
      val tables = scope(new SceneTables(glsl, SceneSizes(objects = 4096)))
      val random = new Random(1)
      val (mesh, material) = (TestParts.mesh(random, "mesh"), Material("plain"))
      val part = ArraySeq(MeshPart(mesh, material))
      val tree = tables.load(Model(mesh, material))
      val wheels = ArraySeq.tabulate(4)(i => Node(s"wheel$i", at(i), part, ArraySeq.empty))
      val car = tables.load(new Model(Node("car", Placement.id, part, wheels), notes = ArraySeq.empty))
      val forest = tables.objects.add(tree, FlatArray.from(ArraySeq.tabulate(1000)(i => at(i))))
      val driven = tables.objects.add(car, FlatArray.from(ArraySeq(at(0))))
      if (hasVersions) {
        driven.lod = NodeLod(distances = ArraySeq(50, 100), childrenAreVersions = true)
        tables.objects.writeLods(driven)
      }

      intercept[IllegalArgumentException](tables.objects.moves.move(forest, 1000, at(0)))
      intercept[IllegalArgumentException](tables.objects.moves.move(forest, at(0)))
      requireQuiet(frame(tables, forest, driven, _))
    }
  }

  private def frame(tables: SceneTables, forest: SceneNode, car: SceneNode, i: Int)(using VulkanDevice): Unit = {
    val moves = tables.objects.moves
    var tree = 0
    while (tree < 1000) {
      moves.move(forest, tree, at(tree + i * 0.01))
      tree += 1
    }
    moves.move(car, at(i))
    moves.move(car.children(i % 4), at(i * 0.5))
    device.queue.run("test/frame")(tables.update(_)).await()
  }
}
