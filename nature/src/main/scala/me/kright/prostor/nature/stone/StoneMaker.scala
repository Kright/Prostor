package me.kright.prostor.nature.stone

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.nature.Noise

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Stones by planes that cut a ball, as frost does. */
private[nature] object StoneMaker {
  def model(shape: StoneShape)(using Arena): Model = {
    val mesh = Mesh.ofVersions(s"stone${shape.seed}", version(shape, rings = 14, sides = 22) -> 0.0, version(shape, rings = 8, sides = 12) -> 0.03 * shape.radius, version(shape, rings = 4, sides = 6) -> 0.11 * shape.radius)
    Model(mesh, StoneMaterial.make)
  }

  private def version(shape: StoneShape, rings: Int, sides: Int)(using Arena): Mesh = {
    val random = new Random(shape.seed)
    val cuts = ArraySeq.fill(12)((Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm, random.between(0.58, 0.92)))
    val (long, high) = (random.between(1.0, 1.35), random.between(0.65, 0.95))

    SolidMesh.loft(s"${rings}x$sides", ArraySeq.tabulate(rings + 1, sides) { (ring, side) =>
      val (rise, turn) = (Math.PI * ring / rings, -2 * Math.PI * side / sides)
      val way = Pga3dVector(Math.sin(rise) * Math.cos(turn), -Math.cos(rise), Math.sin(rise) * Math.sin(turn))
      var far = 1.0
      for ((cut, distance) <- cuts) {
        val towards = way antiDotI cut
        if (towards > 0.05) far = Math.min(far, distance / towards)
      }
      far *= shape.radius * (1 + 0.09 * Noise.octaves(2 * way.x + 7 * shape.seed, 2 * way.y + 3 * way.z, 3))
      // a third of it is in the ground
      Pga3dPoint(long * far * way.x, high * far * way.y + 0.3 * shape.radius, far * way.z / long)
    }).colored { (place, _) =>
      val over = place.y / shape.radius
      LinearColor(Math.clamp(0.8 * over, 0.0, 1.0), Math.clamp(0.25 + 1.8 * over, 0.0, 1.0), 0)
    }
  }
}
