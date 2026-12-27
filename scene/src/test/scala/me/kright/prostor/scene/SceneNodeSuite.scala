package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.model.{Node, Placement}
import me.kright.prostor.scene.gpu.NodeMoves
import me.kright.prostor.scene.TestParts.{bare, motor, placement, placements, tree, withDescendants}
import org.scalatest.funsuite.AnyFunSuite

import java.util.NoSuchElementException
import scala.collection.immutable.ArraySeq
import scala.util.Random

class SceneNodeSuite extends AnyFunSuite {
  private def nodes(random: Random, depth: Int, copiesAtMost: Int = 5): Node = tree(random, "n", depth, copiesAtMost)(ArraySeq.empty)

  test("a node above the root holds the place of the program, unless the root has none of its own") {
    val random = new Random(1)
    val wheel = Node("wheel", placement(random), ArraySeq.empty, ArraySeq.empty)
    val places = placements(random, 1)
    val plain = bare(Node("car", Placement.id, ArraySeq.empty, ArraySeq(wheel)), places)
    assert(plain.children.map(_.name) == ArraySeq("wheel") && (plain.node("wheel") eq plain.children(0)))

    val turned = bare(Node("car", placement(random), ArraySeq.empty, ArraySeq(wheel)), places)
    assert(turned.children.map(_.name) == ArraySeq("car") && turned.children(0).children.map(_.name) == ArraySeq("wheel"))
    assert((turned.node("car") eq turned) && (turned.node("wheel") eq turned.children(0).children(0)))
    assert(turned.node("wheel").toString == "car/car/wheel")
    assert(intercept[NoSuchElementException](turned.node("door")).getMessage == "no node is called 'door', there are car, car/car, car/car/wheel")
  }

  test("random trees at one place and at many: after random moves each moved object is told once and stands where its poses put it, no other is told") {
    for (seed <- 0 until 40) {
      val random = new Random(seed)
      val standCount = if (seed % 2 == 0) 1 else random.between(2, 1300)
      val root = bare(nodes(random, depth = 4, copiesAtMost = if (standCount == 1) 1300 else 5), placements(random, standCount))
      val standing = withDescendants(root)
      val moves = new NodeMoves
      val told = new NodesTold
      moves.touch(root)
      moves.walk(told)

      for (frame <- 0 until 8) {
        if (frame > 0) {
          told.clearTimes()
          val movedNodes = Seq.fill(random.nextInt(4))(standing(random.nextInt(standing.size))).filter(node => node.parent != null || standCount == 1)
          val movedStands = if (standCount > 1) Seq.fill(random.nextInt(4))(random.nextInt(standCount)).flatMap(i => Seq(i, (i + 1) % standCount)) else Nil
          movedNodes.foreach { node =>
            if (random.nextBoolean()) moves.move(node, placement(random))
            else {
              val scale = node.places(0).scale
              moves.move(node, motor(random))
              assert(node.places(0).scale == scale)
            }
          }
          movedStands.foreach(stand => moves.move(root, stand, placement(random)))
          moves.walk(told)

          def isMoved(node: SceneNode, stand: Int): Boolean = {
            val parent = node.parent
            movedNodes.exists(_ eq node) || (if (parent == null) movedStands.contains(stand) else isMoved(parent, stand))
          }

          for (node <- standing; i <- 0 until node.objectCount) {
            val stand = i / (node.objectCount / standCount)
            assert(told.times(node, i) == (if (isMoved(node, stand)) 1 else 0), s"$node, object $i, seed $seed, frame $frame")
          }
        }
        for (node <- standing; i <- 0 until node.objectCount) {
          assert(told.place(node, i) == TestParts.standing(node, i), s"$node, object $i, seed $seed, frame $frame")
        }
      }
    }
  }

  test("a place in the world is the same written into an array") {
    val random = new Random(2)
    val into = FlatArray[Placement](3)
    val point = Pga3dPoint(1, 2, 3)
    for (standCount <- Seq(1, 5)) {
      val root = bare(nodes(random, depth = 4), placements(random, standCount))
      for (node <- withDescendants(root); stand <- 0 until standCount) {
        node.writeInWorld(into, 1, stand)
        assert((into(1)(point) - node.inWorld(stand)(point)).norm < 1e-9, s"$node, stand $stand")
      }
    }
  }

  test("a walk with nothing moved tells nothing") {
    val random = new Random(1)
    val moves = new NodeMoves
    val root = bare(nodes(random, depth = 2), placements(random, 3))
    moves.move(root, 1, Pga3dMotor.id)
    moves.walk(new NodesTold)
    moves.walk((node, _, _, _) => fail(s"$node is told"))
  }

  test("a move that does not say which of many places, or gives a node below the root one, is refused") {
    val random = new Random(1)
    val wheel = Node("wheel", placement(random), ArraySeq.empty, ArraySeq.empty)
    val fleet = bare(Node("car", Placement.id, ArraySeq.empty, ArraySeq(wheel)), placements(random, 3))
    val moves = new NodeMoves
    assert(intercept[IllegalArgumentException](moves.move(fleet, Pga3dMotor.id)).getMessage.contains("car stands at 3 places, name the one that moves"))
    assert(intercept[IllegalArgumentException](moves.move(fleet.node("wheel"), 1, Pga3dMotor.id)).getMessage
      .contains("car/wheel has no stands of its own, it stands where its parent does"))
    assert(intercept[IllegalArgumentException](moves.move(fleet, 3, Pga3dMotor.id)).getMessage.contains("car stands at 3 places and is asked to move at the place 3, they count from 0"))
    assert(intercept[IllegalArgumentException](bare(wheel, FlatArray[Placement](0))).getMessage.contains("wheel is to stand at no place"))
    moves.walk((node, _, _, _) => fail(s"$node is told"))
  }
}
