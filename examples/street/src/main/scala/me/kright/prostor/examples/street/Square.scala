package me.kright.prostor.examples.street

import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq

/** Asphalt with houses and trees round it, that look at it; its middle is zero. `StreetModels.square(Square.side)` is its ground. */
object Square {
  val side = 90.0

  /** @param open sides that a street goes out of in the middle: 0 is towards -z, 1 to +x, 2 to +z, 3 to -x */
  def roadside(open: Set[Int] = Set.empty): Roadside = {
    /** @param free metres at each side of the middle of a street */
    def around(away: Double, free: Double)(isThere: Int => Boolean): ArraySeq[Placement] = {
      val every = 15.0
      for (turn <- ArraySeq.range(0, 4); i <- 0 until (side / every).toInt; along = every * (i + 0.5) - side / 2
           if isThere(i + turn) && !(open(turn) && Math.abs(along) < free)) yield {
        val angle = turn * Math.PI / 2
        val (toX, toZ) = (Math.sin(angle), -Math.cos(angle))
        Placement.at(away * toX + along * toZ, -0.06, away * toZ - along * toX, yaw = angle)
      }
    }

    Roadside(
      houses = ArraySeq.tabulate(HouseKind.all.size)(kind => around(away = side / 2 + 9, free = 30)(_ % 3 == kind)),
      trees = around(away = side / 2 + 3, free = 15)(_ => true))
  }
}
