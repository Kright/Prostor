package me.kright.prostor.scene

import me.kright.prostor.scene.gpu.RangePool

import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class GeometrySizeSuite extends AnyFunSuite {
  test("limits are parted without a rest between vertices, words and versions, and never over what was given") {
    for (bytes <- Seq(SceneLimits.leastGeometryBytes, 10_000_000L, 500L << 20, 3L << 30); share <- Seq(0.4, 0.6, 0.65)) {
      val limits = SceneLimits(geometryBytes = bytes, vertexShare = share)
      val room = limits.geometry
      assert(room.bytes <= bytes && bytes - room.bytes < 64, s"$limits: $room")
      assert(Math.abs(room.vertexShare - share) < 0.001, s"$limits: $room")
      assert(room.versions * GeometrySize.versionBytes <= bytes / 64 && room.versions <= (1 << 19))
    }
  }

  test("limits that make no scene are refused by name") {
    def refusal(limits: => SceneLimits): String = intercept[IllegalArgumentException](limits).getMessage

    assert(refusal(SceneLimits(geometryBytes = 1000)) == "geometryBytes of a scene is 1000, it is 65536 at least")
    assert(refusal(SceneLimits(geometryBytes = 1 << 20, vertexShare = 1)) == "vertexShare of a scene is 1.0, it is between 0 and 1")
    assert(refusal(SceneLimits(geometryBytes = 1 << 20, imageBytes = -1)) == "imageBytes of a scene is -1")
    assert(refusal(SceneLimits(geometryBytes = 8L << 30)).contains("at most 134217728 vertices, 536870912 words"))
  }

  test("a mesh takes whole words for its indices, one a colour, and the versions of its chains") {
    val random = new Random(1)
    val mesh = TestParts.mesh(random, "odd", vertexCount = 50, triangleCount = 28, lods = 2, isColored = true)(using Arena.ofAuto())
    assert(mesh.indices.size == 111 && GeometrySize.of(mesh) == GeometrySize(vertices = 50, words = 56 + 50, versions = 5))
    assert(GeometrySize.of(3, indices = 3, lods = 1, hasColors = false, isWide = false) == GeometrySize(3, 2, 2))
    assert(GeometrySize.of(3, indices = 3, lods = 1, hasColors = false, isWide = true) == GeometrySize(3, 3, 2))
  }

  test("two pools of a fixed length, filled to 85 % by meshes of up to 0.3 % of them, refuse less than one in 5000") {
    val room = SceneLimits(geometryBytes = 500L << 20).geometry
    val comers = 60_000
    for (seed <- 0 until 3) {
      val random = new Random(seed)
      val vertices = new RangePool("test/vertices", room.vertices.toInt)
      val words = new RangePool("test/words", room.words.toInt)
      val kept = ArrayBuffer[(size: GeometrySize, vertex: Int, word: Int)]()
      def fillWith(size: GeometrySize): Double =
        Math.max((vertices.taken + size.vertices) / room.vertices.toDouble, (words.taken + size.words) / room.words.toDouble)

      var refused = 0
      for (_ <- 0 until comers) {
        val count = Math.exp(random.between(Math.log(100), Math.log(0.003 * room.vertices)))
        // 2 to 14 indices a vertex, as models have
        val size = GeometrySize(count.toInt, words = Math.min(count * random.between(1.0, 7.0), 0.003 * room.words).toInt, versions = 0)
        while (fillWith(size) > 0.85) {
          val gone = kept.remove(random.nextInt(kept.size))
          vertices.give(gone.vertex, gone.size.vertices.toInt)
          words.give(gone.word, gone.size.words.toInt)
        }
        if (vertices.longest < size.vertices || words.longest < size.words) refused += 1
        else kept += ((size, vertices.take(size.vertices.toInt), words.take(size.words.toInt)))
      }
      info(s"$refused of $comers refused; at the end ${kept.size} meshes, ${vertices.holeCount} holes")
      assert(refused < comers / 5000)
    }
  }
}
