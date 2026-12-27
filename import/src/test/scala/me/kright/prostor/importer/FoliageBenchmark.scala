package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.importer.leaves.LeafMaterial
import me.kright.prostor.model.*

import java.lang.foreign.{Arena, MemorySegment}
import java.lang.management.ManagementFactory
import java.util.Locale
import java.util.concurrent.{Callable, Executors}
import java.util.zip.CRC32
import scala.jdk.CollectionConverters.*
import scala.util.{Random, Using}

/** What preparing foliage costs: a tree, and what a game joins into one mesh: grass, bushes, a hedge, a wood of cards, over hundreds of metres.
 *
 * Arguments: threads, each with a mesh of its own at a time; rounds, of which the first half is to warm up; meshes in a round; names of cases, all without them.
 * It prints milliseconds of a processor for a mesh, and a sum of the bytes that came out: what is only faster gives the same. */
object FoliageBenchmark {
  private val cases: Vector[(name: String, make: Arena ?=> Mesh)] = Vector(
    (name = "tree", make = trees(count = 1, leaves = 260, leaf = 1.2, over = 0)),
    (name = "large tree", make = trees(count = 1, leaves = 4000, leaf = 0.4, over = 0)),
    (name = "meadow", make = MeshShapes.tufts(count = 3400, side = 1.15, over = 280)),
    (name = "bushes", make = MeshShapes.tufts(count = 3850, side = 1.1, over = 220)),
    (name = "hedge", make = MeshShapes.tufts(count = 1000, side = 1.3, over = 260, across = 3)),
    (name = "pines", make = trees(count = 300, leaves = 18, leaf = 5, over = 400)))

  private val clock = ManagementFactory.getThreadMXBean.nn

  def main(args: Array[String]): Unit = {
    Locale.setDefault(Locale.ROOT)
    val (threads, rounds, meshes) = (args(0).toInt, args(1).toInt, args(2).toInt)
    val chosen = if (args.length > 3) cases.filter(it => args.drop(3).contains(it.name)) else cases
    Using.resource(Executors.newFixedThreadPool(threads)) { pool =>
      Using.resource(Arena.ofShared()) { memory =>
        given Arena = memory
        ModelImport.loadNatives()
        for (it <- chosen) {
          val mesh = it.make
          val ms = for (_ <- 0 until rounds) yield {
            val tasks = Vector.fill(meshes)((() => {
              val began = clock.getCurrentThreadCpuTime
              prepared(mesh)
              (clock.getCurrentThreadCpuTime - began) / 1e6
            }): Callable[Double])
            pool.invokeAll(tasks.asJava).asScala.map(_.get).sum / meshes
          }
          val measured = ms.drop(rounds / 2).sorted
          println(f"${it.name}%-11s ${mesh.indices.size / 3}%6d triangles ${measured(measured.size / 2)}%9.2f ms, ${measured.head}%.2f to ${measured.last}%.2f   ${prepared(mesh)}")
        }
      }
    }
  }

  private def prepared(mesh: Mesh): String = Using.resource(Arena.ofShared()) { memory =>
    val made = MeshPreparer.prepare(mesh, withTangents = false, leaves = new LeafMaterial(isTwoSided = true, _ => 0.4))(using memory)
    val sum = new CRC32
    for (stream <- Vector(made.positions.memory, made.surface.memory, made.indices.memory)) sum.update(stream.asByteBuffer)
    f"${made.lods.size}%2d versions, the last of ${made.lods.last.indexCount / 3}%4d, bytes ${sum.getValue}%08x"
  }

  /** @param over metres a side of the square they stand on, 0 for one at zero */
  private def trees(count: Int, leaves: Int, leaf: Double, over: Double)(using Arena): Mesh = {
    val random = new Random(5)
    val crown = MeshShapes.crown(leaves, leaf)
    joined("trees", Vector.fill(count)((crown, Pga3dVector(over * random.nextDouble(), 3 + 4 * random.nextDouble(), over * random.nextDouble()))))
  }

  private def joined(name: String, meshes: Vector[(Mesh, Pga3dVector)])(using Arena): Mesh = {
    def gathered[T](f: (Mesh, Pga3dVector, Int) => T): Iterator[T] =
      meshes.iterator.flatMap((mesh, place) => Iterator.tabulate(mesh.positions.size)(f(mesh, place, _)))

    val firsts = meshes.scanLeft(0)((sum, it) => sum + it._1.positions.size)
    Mesh(name, FlatArray.from(gathered((mesh, place, i) => mesh.positions(i) + place)),
      meshes.zip(firsts).flatMap((it, first) => Vector.tabulate(it._1.indices.size)(i => it._1.indices(i) + first)).toArray,
      FlatArray.from(gathered((mesh, _, i) => Uv(mesh.surface.u(i), mesh.surface.v(i)))),
      FlatArray.from(gathered((mesh, _, i) => mesh.surface.normal(i))))
  }
}
