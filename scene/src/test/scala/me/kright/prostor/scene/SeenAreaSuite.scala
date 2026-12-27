package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.{Mesh, SeenArea, SolidMesh}
import org.scalactic.Tolerance
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.util.Using

class SeenAreaSuite extends AnyFunSuite, Tolerance {
  private def requireSeen(mesh: Arena ?=> Mesh, expected: SeenArea, share: Double): Unit = Using.resource(Arena.ofShared()) { arena =>
    val found = SeenArea.of(mesh(using arena))
    val room = share * Seq(expected.x, expected.y, expected.z).max
    assert(found.x === expected.x +- room && found.y === expected.y +- room && found.z === expected.z +- room)
  }

  test("of a box, wherever it stands") {
    requireSeen(SolidMesh.box("box", Pga3dAABB(Pga3dPoint(5, 6, 7), Pga3dPoint(7, 9, 11))), SeenArea(3 * 4, 2 * 4, 2 * 3), share = 1e-6)
  }

  test("of a ball, a disc and a sheet that is seen from one side") {
    requireSeen(TestShapes.sphere(), SeenArea.ball(2), share = 0.01)
    requireSeen(SolidMesh.cylinder("tube", radius = 0.5, length = 3, sides = 256), SeenArea(Math.PI / 4, 3, 3), share = 0.001)
    requireSeen(TestShapes.wall(3), SeenArea(0, 0, 9), share = 1e-6)
    assert(SeenArea.disc(2).z === SeenArea.ball(2).z +- 1e-12)
  }

  test("a sum, and a thing that grows") {
    assert(SeenArea(1, 2, 3) + SeenArea(10, 20, 30) == SeenArea(11, 22, 33) && SeenArea(1, 2, 3).scaled(3) == SeenArea(9, 18, 27))
  }
}
