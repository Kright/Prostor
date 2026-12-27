package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.examples.street.StreetModels
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Meshes of 0.3 to 2 million triangles near the eye: an object is seen, and most of its triangles are not. `street-finest` is the reference with many small
 * objects, `street` the control. */
object DenseScenes {
  private def dense(name: String, shows: String, from: Pga3dPoint, to: Pga3dPoint, isUsual: Boolean = true)(fill: ProstorApp => Unit): BenchScene =
    new BenchScene(name, shows, width = 1280, height = 800, isUsual = isUsual)((app, _) => {
      fill(app)
      val view = app.look(Placement.looking(from, to).pose)
      () => BenchView(view)
    })

  /** in three rows, turned by chance */
  private val ofKnots: FlatArray[Placement] = {
    val random = new Random(4)
    FlatArray.from(ArraySeq.tabulate(12)(i => Placement.at(3.4 * (i % 4 - 1.5), 1.55, 5 + 3.4 * (i / 4), yaw = random.nextDouble() * 6, pitch = random.nextDouble() * 6)))
  }

  private def knots(name: String, shows: String, limits: LodLimits, isUsual: Boolean): BenchScene =
    dense(name, shows, from = Pga3dPoint(0.4, 1.7, 0), to = Pga3dPoint(0, 1.5, 5), isUsual) { app =>
      app.build("ground")(StreetModels.square(side = 200))
      app.build("knots", ofKnots)(DenseModels.knot(limits))
    }

  private val whole: ArraySeq[BenchScene] = ArraySeq(
    dense("dense-pillar", "one mesh of a million triangles a step away, versions by the distance: most of it is outside of the display or behind itself",
      from = Pga3dPoint(0, 1.6, -1.5), to = Pga3dPoint(0.25, 1.5, 0)) { app =>
      app.build("ground")(StreetModels.square(side = 200))
      app.build("pillar")(DenseModels.pillar)
    },
    knots("dense-knots", "twelve knots of 320 000 triangles that hide parts of each other and of themselves, versions by the distance", LodLimits.none, isUsual = true),
    knots("dense-knots-finest", "the same, the finest version alone, fixed", LodLimits(most = 1), isUsual = false),
    dense("dense-ground", "hills of two million triangles in one mesh, seen by who stands on them; one version, for the eye is inside of its ball and would get the finest",
      from = Pga3dPoint(0, 1.7 + DenseModels.hills.height(0, 0), 0), to = Pga3dPoint(5, 1.5 + DenseModels.hills.height(0, 0), 20)) { app =>
      app.build("hills")(DenseModels.ground)
    },
    dense("dense-rocks", "a scanned shore of 1.3 million triangles in one mesh of two sides, from a file, seen by who stands on it, versions by the distance",
      from = Pga3dPoint(-6, 3.2, 2), to = Pga3dPoint(-6, 1.2, 12)) { app =>
      app.load(BenchModels.folder.resolve("coast_rocks_02/coast_rocks_02.gltf"))
    })

  val all: ArraySeq[BenchScene] = whole ++ whole.map(_.withMeshlets())
}


/** made by a seed */
private object DenseModels {
  private val stone = Material("stone", baseColor = LinearColor(0.52, 0.47, 0.4), roughness = 0.8)
  private val grass = Material("grass", baseColor = LinearColor(0.13, 0.18, 0.07), roughness = 0.95)

  /** 200 metres to each side, a height each 0.2 */
  lazy val hills: HeightMap = {
    val bumps = new Bumps(seed = 3, (70, 3.5), (23, 1.1), (6, 0.25), (1.3, 0.05))
    HeightMap.around(half = 100, cell = 0.2)((x, z) => bumps(Pga3dPoint(x, 0, z)))
  }

  def ground(using Arena): Model = Model(Node("hills", parts = hills.tiles("hills", cells = hills.columns - 1).map(MeshPart(_, grass, limits = LodLimits(most = 1)))))

  /** 3 metres high, a metre thick, a vertex each 3 mm upwards and each 6 around */
  def pillar(using Arena): Model = {
    val (rows, sides) = (1000, 512)
    val bumps = new Bumps(seed = 1, (0.9, 0.05), (0.31, 0.02), (0.1, 0.006), (0.03, 0.0015))
    val outlines = ArraySeq.tabulate(rows + 1) { row =>
      val y = 3.0 * row / rows
      ArraySeq.tabulate(sides) { side =>
        val around = 2 * Math.PI * side / sides
        val outwards = Pga3dVector(Math.sin(around), 0, Math.cos(around))
        val within = 0.5 + 0.08 * Math.sin(2.1 * y + 0.6)
        val point = Pga3dPoint(0, y, 0) + outwards * within
        point + outwards * bumps(point)
      }
    }
    Model(SolidMesh.loft("pillar", outlines), stone)
  }

  /** a pipe that goes twice around a ring and three times through it, 3 metres wide */
  def knot(limits: LodLimits)(using Arena): Model = {
    val (rows, sides) = (1000, 160)
    val bumps = new Bumps(seed = 2, (0.7, 0.04), (0.23, 0.015), (0.08, 0.005))

    /** on the ring, and the way out of it */
    def way(t: Double): (Pga3dPoint, Pga3dVector) = {
      val (around, through) = (2 * t, 3 * t)
      val out = Pga3dVector(Math.cos(through) * Math.cos(around), Math.cos(through) * Math.sin(around), Math.sin(through))
      (Pga3dPoint(0.95 * Math.cos(around), 0.95 * Math.sin(around), 0) + out * 0.4, out)
    }

    val outlines = ArraySeq.tabulate(rows) { row =>
      val t = 2 * Math.PI * row / rows
      val (center, out) = way(t)
      val along = way(t + 1e-4)._1 - way(t - 1e-4)._1
      val aside = Pga3dVector.crossRightHanded(along, out).normalizedByNorm
      ArraySeq.tabulate(sides) { side =>
        val around = 2 * Math.PI * side / sides
        val outwards = out * Math.cos(around) + aside * Math.sin(around)
        val point = center + outwards * 0.17
        point + outwards * bumps(point)
      }
    }
    Model(Node("knot", parts = ArraySeq(MeshPart(SolidMesh.loft("knot", outlines, isRing = true), stone, limits = limits))))
  }
}


/** @param waves the length of each and how high it goes, metres */
private final class Bumps(seed: Int, waves: (Double, Double)*) {
  private val random = new Random(seed)
  /** four directions for each length */
  private val all = ArraySeq.from(for ((length, height) <- waves; _ <- 0 until 4) yield {
    val way = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm
    (way * (2 * Math.PI / length), random.nextDouble() * 6, height / 2)
  })

  def apply(point: Pga3dPoint): Double = {
    var sum = 0.0
    for ((way, phase, height) <- all) sum += height * Math.sin(way.x * point.x + way.y * point.y + way.z * point.z + phase)
    sum
  }
}
