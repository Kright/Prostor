package me.kright.prostor.region

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** A square kilometre around 0, 0: a grid of streets with houses along them, a river with two bridges, a park with a pond. */
object GridTown {
  private val (xs, zs) = (ArraySeq(-450.0, -300.0, -150.0, 0.0, 200.0, 350.0, 510.0), ArraySeq(-450.0, -330.0, -210.0, -90.0, 30.0, 150.0, 270.0, 390.0))

  private val streets: ArraySeq[Street] = {
    def along(z: Double, xs: ArraySeq[Double], bridge: BridgeStructure | Null = null): Street =
      Street.of(GroundLine.of(xs.map(GroundPoint(_, z))*), if (z == 30) StreetKind.Secondary else StreetKind.Residential, bridge = bridge)
    xs.map(x => Street.of(GroundLine.of(zs.map(GroundPoint(x, _))*), if (x == 0) StreetKind.Secondary else StreetKind.Residential)) ++
      zs.flatMap(z => ArraySeq(along(z, xs.filter(_ <= 0)), along(z, xs.filter(_ >= 200)))) ++ ArraySeq(30.0, -330.0).map(along(_, ArraySeq(0.0, 200.0), BridgeStructure.Beams))
  }

  private val houses: ArraySeq[Building] = {
    val random = new Random(3)
    for ((west, east) <- xs.zip(xs.tail) if west != 0; (north, south) <- zs.zip(zs.tail) if west != -300 || north != -90; z <- ArraySeq(north + 12, south - 24); x <- (west + 12).toInt to (east - 26).toInt by 16 if random.nextInt(8) > 0)
      yield Building.of(GroundShape.rectangle(x, z, x + 14, z + 12), levels = 2 + random.nextInt(4))
  }

  def region(rails: ArraySeq[Rail] = ArraySeq.empty): Region = Region.of("grid town", streets, houses,
    areas = ArraySeq(RegionArea.of(GroundShape.rectangle(-290, -80, -160, 20), AreaKind.Park)),
    waters = ArraySeq(RegionWater.of(GroundShape.rectangle(60, -500, 115, 500), WaterKind.River), RegionWater.of(GroundShape.rectangle(-250, -50, -210, -25))),
    rails = rails)
}
