package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dEdge, Pga3dOBB}
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.Placement
import org.scalatest.funsuite.AnyFunSuite

class BoxPlaceSuite extends AnyFunSuite {
  test("a box answers as Pga3dOBB does, for ways along its sides and in them too; one that is aside is never met") {
    val random = new java.util.Random(1)
    def point(size: Double) = Pga3dPoint(size * (random.nextDouble() - 0.5), size * (random.nextDouble() - 0.5), size * (random.nextDouble() - 0.5))
    var between, aside = 0
    for (i <- 0 until 20_000) {
      val turn = if (i % 4 == 0) Placement.id else Placement.at(random.nextInt(3), 0, random.nextInt(3), yaw = random.nextDouble() * 6, pitch = random.nextDouble())
      val box = turn.pose.sandwich(Pga3dOBB(Pga3dAABB(Pga3dPoint(-1, -0.5, -2), Pga3dPoint(1, 0.7, 2))))
      val from = point(10)
      val to = if (i % 8 == 0) Pga3dPoint(from.x, from.y, -from.z) else point(10)
      val place = new BoxPlace(box)
      assert(place.contains(to.x, to.y, to.z) == box.contains(to))
      val isBetween = place.isBetween(from.x, from.y, from.z, to.x, to.y, to.z)
      assert(isBetween == box.intersects(Pga3dEdge(from, to)), s"$box from $from to $to")
      if (isBetween) between += 1
      val radius = random.nextDouble()
      val isAside = place.isAside(from.x, from.y, from.z, to.x, to.y, to.z, radius)
      if (isAside) aside += 1
      val within = to + (point(1) - Pga3dPoint(0, 0, 0)) * radius
      assert(!isAside || !(isBetween || place.isBetween(from.x, from.y, from.z, within.x, within.y, within.z) || place.isBetween(to.x, to.y, to.z, within.x, within.y, within.z)))
    }
    assert(between > 1000 && between < 19_000 && aside > 1000 && aside < 19_000)
  }
}
