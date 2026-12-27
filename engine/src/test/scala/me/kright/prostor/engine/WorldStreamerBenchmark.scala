package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.loading.{GrainByPixels, PartFile, WorldPart}
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.SceneLimits
import me.kright.prostor.vulkan.*

import java.nio.file.Path
import java.util.concurrent.locks.LockSupport
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** How long [[WorldStreamer.follow]] holds the loop from the first frame of a program on, and how long a plan takes: `WorldStreamerBenchmark <parts> <files> <folder>`. */
object WorldStreamerBenchmark {
  def main(options: Array[String]): Unit = {
    val (partCount, fileCount, folder) = (options(0).toInt, options(1).toInt, Path.of(options(2)))
    val files = Array.tabulate(fileCount)(i => TestHillFile.write(folder.resolve(s"hill-$i").resolve("hill.gltf")))
    Using.resource(new ProstorApp("world", 320, 200, new HeadlessRun(Int.MaxValue, loadsAtOnce = false), cache = folder.resolve("cache"),
      sceneLimits = _ => SceneLimits(geometryBytes = 200L << 20, imageBytes = 500L << 20, objects = 1 << 18, materials = 1 << 12))) { app =>
      val begun = System.nanoTime()
      val world = app.world
      println(f"the world is made in ${(System.nanoTime() - begun) / 1e6}%.1f ms")
      world.rule = new GrainByPixels(pixels = 0.01)
      val side = Math.ceil(Math.sqrt(partCount)).toInt
      for (i <- 0 until partCount) {
        val (x, z) = (20.0 * (i % side), 20.0 * (i / side))
        world.add(WorldPart(s"$i", Pga3dAABB(Pga3dPoint(x - 4, -3, z - 4), Pga3dPoint(x + 8, 3, z + 18)), PartFile(files(i % fileCount), Placement.at(x, 0, z))))
      }

      val followNs = ArrayBuffer[Long]()

      def go(frames: Int, metresAFrame: Double): Unit = for (i <- 0 until frames) {
        app.nextFrame()
        val viewpoint = app.look(Pga3dTranslator.addVector(Pga3dVector(5, 2, metresAFrame * i)).toMotor).copy(forecast = Pga3dVector(0, 0, 120 * metresAFrame))
        val from = System.nanoTime()
        world.follow(viewpoint)
        followNs += System.nanoTime() - from
        app.draw(viewpoint)
        LockSupport.parkNanos(4_000_000)
      }

      def tell(what: String): Unit = {
        val sorted = followNs.sorted
        println(f"$what: ${followNs.size} frames, follow median ${sorted(sorted.size / 2) / 1e6}%.3f ms, the longest ${sorted.takeRight(6).reverse.map(ns => f"${ns / 1e6}%.2f").mkString(", ")}; " +
          s"missing ${world.missing}, settled ${world.isSettled}, coarser ${world.coarser}")
        followNs.clear()
      }

      go(1200, metresAFrame = 0)
      tell("the start")
      go(1200, metresAFrame = 1)
      tell("120 m/s")
      go(600, metresAFrame = 0)
      tell("back in one frame")
      go(600, metresAFrame = 0)
      tell("nobody moves")
    }
  }
}
