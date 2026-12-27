package me.kright.prostor.importer

import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq
import scala.util.Using

/**
 * Times of a whole model on 1, 8 and 16 threads; "rounds" prepares one again and again and prints the memory of the process.
 * Arguments: "made", or a file of glTF, or "rounds" with a file and a number, a small model of the tests without them.
 */
object ModelBenchmark {
  def main(args: Array[String]): Unit =
    Using.resource(Arena.ofShared()) { memory =>
      given Arena = memory
      args(0) match {
        case "rounds" => rounds(if (args.length > 1) GltfReader.read(Path.of(args(1))) else TestModels.varied, count = args.lift(2).fold(400)(_.toInt))
        case "made" => times(made)
        case file => times(GltfReader.read(Path.of(file)))
      }
    }

  private def times(model: Model): Unit = {
    val meshes = ModelAssertions.parts(model).map(_.mesh).distinct
    val images = ModelAssertions.parts(model).flatMap(part => ModelAssertions.textures(part.material)).map(_.image).distinct
    println(s"${meshes.map(_.lods(0).indexCount / 3).sum} triangles in ${meshes.size} meshes, ${images.size} images")
    val folder = Files.createTempDirectory("prostor-benchmark")
    for (round <- 1 to 3; threads <- Vector(16, 8, 1)) {
      measure(s"round $round, $threads threads", threads)(ModelImport.prepare(model, _))
      if (round == 1 && threads == 16) measure("fills the cache, 16 threads", threads)(ModelImport.prepare(model, _, cache = ImageCache(folder)))
      measure(s"round $round, $threads threads, images from the cache", threads)(ModelImport.prepare(model, _, cache = ImageCache(folder)))
      measure(s"round $round, $threads threads, not compressed", threads)(ModelImport.prepare(model, _, ImportSettings(compress = false)))
    }
    Files.list(folder).forEach(Files.delete(_))
    Files.delete(folder)
  }

  private def measure(name: String, threads: Int)(action: Executor => Arena ?=> Model): Unit = {
    def timed(executor: Executor): Double = Using.resource(Arena.ofShared()) { memory =>
      val start = System.nanoTime()
      action(executor)(using memory).notes.foreach(println)
      (System.nanoTime() - start) / 1e9
    }
    val seconds = if (threads == 1) timed(_ => ()) else TestExecutors.pool(threads - 1)(timed)
    println(f"$name%-50s $seconds%7.2f s")
  }

  private def rounds(model: Model, count: Int): Unit =
    TestExecutors.pool(threads = 7) { executor =>
      for (round <- 1 to count) {
        Using.resource(Arena.ofShared())(memory => ModelImport.prepare(model, executor)(using memory))
        if (round % (count / 8) == 0) println(s"$round rounds, ${residentMegabytes()} MB")
      }
    }

  private def residentMegabytes(): Long = {
    System.gc()
    Files.readString(Path.of("/proc/self/statm")).split(" ")(1).toLong * 4096 >> 20
  }

  /** four pieces of a terrain that touch, a million triangles, under three materials with ten images of 2048² */
  private def made(using Arena): Model = {
    val side = 2048
    val grain = TestImages.noise(side, side, seed = 1)
    def image(name: String)(texel: (Int, Int, Int) => Int): Texture =
      TestModels.texture(TestImages.png(name, TestImages.make(side, side)((x, y) => texel(x, y, grain(x, y)))))
    def waves(x: Int, y: Int, grain: Int, channel: Int): Int =
      (120 + 60 * Math.sin(x * 0.02 + channel) + 50 * Math.sin(y * 0.03 - channel) + (grain >> 8 * channel & 15)).toInt
    def colors(name: String): Texture =
      image(name)((x, y, grain) => Pixels.pack(waves(x, y, grain, 0), waves(x, y, grain, 1), waves(x, y, grain, 2), 255))
    def normals(name: String): Texture =
      image(name)((x, y, grain) => Pixels.pack(waves(x, 0, grain, 0) / 2 + 64, waves(0, y, grain, 1) / 2 + 64, 230, 255))

    val materials = Vector("rock", "soil", "moss").map { name =>
      Material(name, baseColorMap = colors(name), normalMap = normals(name), surfaceMap = colors(name),
        emissionMap = if (name == "rock") colors("lava") else null)
    }
    val parts = ArraySeq.tabulate(4) { i =>
      MeshPart(MeshShapes.terrain(cells = 354, minX = 14 * (i % 2), minZ = 14 * (i / 2), side = 14, MeshShapes.noisy), materials(i % 3))
    }
    new Model(Node("made", Placement.id, parts, children = ArraySeq.empty), ArraySeq.empty)
  }
}
