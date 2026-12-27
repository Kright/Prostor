package me.kright.prostor.scene

import me.kright.prostor.model.{Mesh, MeshLod, PositionStream}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class GeometryPoolSuite extends SceneTablesSuite {
  private def withPool[T](body: GeometryPool => T)(using VulkanDevice): T = withScope(scope => body(scope(new GeometryPool(glsl, small))))

  private def positionsInto(readback: VulkanReadback, geometry: GeometryPool, of: PooledMesh)(list: VulkanCommandList): Unit = {
    list.read(geometry.positions.complete(list).slice(of.firstVertex, of.mesh.positions.size), readback)
  }

  deviceTest("every byte of random meshes reads back while the pool grows and others go: both widths of indices, with colours and without") {
    withPool { geometry =>
      val random = new Random(1)
      val kept = ArrayBuffer[PooledMesh]()
      for (i <- 0 until 40) {
        val mesh = if (i % 10 == 9) TestParts.mesh(random, s"wide $i", vertexCount = 65_600 + i, isColored = random.nextBoolean())
          else TestParts.mesh(random, s"$i", random.between(3, 200), triangleCount = 27, lods = random.between(1, 4), isColored = random.nextBoolean())
        kept += geometry.take(mesh)
        if (random.nextInt(3) == 0) geometry.give(kept.remove(random.nextInt(kept.size)))
        if (random.nextInt(3) == 0) device.queue.run("test/frame")(geometry.complete(_))
      }
      for (_ <- 0 until 2) device.queue.run("test/frame")(geometry.complete(_)).await()
      assert(device.lifetimes.live.size == geometry.memory.size + 1, "of each buffer the newest alone, and the program of changes")
      kept.foreach(requireInPool(geometry, _))
      assert(records(geometry.versions, 0, 1) == ArraySeq(LodVersion.end))

      kept.foreach(geometry.give)
      for (_ <- 0 until 2) device.queue.run("test/empty")(_ => ()).await()
      device.queue.flush()
      assert(geometry.memory.map(_.used).sum == 16, "of the empty chain")
    }
  }

  deviceTest("one Mesh object is one mesh of the pool until the last gives it back") {
    withPool { geometry =>
      val random = new Random(1)
      val mesh = TestParts.mesh(random, "wheel")
      val pooled = geometry.take(mesh)
      assert((geometry.take(mesh) eq pooled) && geometry.vertexNumbers.taken == mesh.positions.size)
      geometry.give(pooled)
      device.queue.run("test/empty")(_ => ()).await()
      geometry.take(TestParts.mesh(random, "another"))
      requireInPool(geometry, pooled)
    }
  }

  deviceTest("closed in the middle of a list, and with a list in flight, it is still read there; its place is taken when both are done") {
    withScope { scope =>
      val geometry = scope(new GeometryPool(glsl, small))
      val random = new Random(1)
      val mesh = TestParts.mesh(random, "leaving")
      val leaving = geometry.take(mesh)
      val early, late = scope(new VulkanReadback("test/read", mesh.positions.memory.byteSize))
      device.queue.flush().await()
      scope(new VulkanTestGate).holding {
        device.queue.run("test/early")(positionsInto(early, geometry, leaving))
        device.queue.run("test/late") { list =>
          geometry.give(leaving)
          assert(geometry.take(TestParts.mesh(random, "a newcomer")).firstVertex != leaving.firstVertex)
          positionsInto(late, geometry, leaving)(list)
        }
        device.queue.run("test/next")(_ => ())
        assert(geometry.take(TestParts.mesh(random, "another newcomer")).firstVertex != leaving.firstVertex)
        device.queue.flush()
      }
      requireSame(early.await(), mesh.positions.memory, "in flight")
      requireSame(late.await(), mesh.positions.memory, "being recorded")
      for (_ <- 0 until 2) device.queue.run("test/empty")(_ => ()).await()
      assert(geometry.take(TestParts.mesh(random, "the last")).firstVertex == leaving.firstVertex)
    }
  }

  deviceTest("a mesh and its lod are found by the number of a version until it leaves the pool, and `changes` tells of both") {
    withPool { geometry =>
      val random = new Random(1)
      val kept = ArraySeq.tabulate(20)(i => geometry.take(TestParts.mesh(random, s"$i", triangleCount = 81, lods = 1 + i % 4)))
      val changes = geometry.changes
      assert(geometry.meshOf(0) == null && geometry.meshOf(geometry.versionNumbers.end) == null)
      for (pooled <- kept) {
        val lods = pooled.mesh.lods.size
        for (lod <- 0 until lods; version <- Seq(pooled.firstVersion + lod, pooled.chainOf(lod))) {
          assert((geometry.meshOf(version) eq pooled) && pooled.lodOf(version) == lod)
        }
        val ends = (pooled.firstVersion + lods) +: (0 until lods - 1).map(pooled.chainOf(_) + 1)
        for (version <- ends) assert((geometry.meshOf(version) eq pooled) && pooled.lodOf(version) == -1)
      }

      assert(geometry.changes == changes)
      geometry.give(kept(7))
      assert(geometry.changes != changes && geometry.meshOf(kept(7).firstVersion) == null && (geometry.meshOf(kept(8).firstVersion) eq kept(8)))
      device.queue.flush().await()
    }
  }

  deviceTest("the record of a version that is not there has its own error, and the triangles of the finest one that is") {
    withPool { geometry =>
      val whole = LeveledShapes.ball()
      val part = LeveledShapes.from(2, whole)
      val pooled = geometry.take(part)
      val ofWhole = geometry.take(whole)
      val chain = records(geometry.versions, pooled.firstVersion, 5)
      assert(chain.map(_.error) == records(geometry.versions, ofWhole.firstVersion, 5).map(_.error) && chain.init.map(_.error).distinct.size == 4)
      assert(chain.map(_.indexCount) == ArraySeq(2, 2, 2, 3).map(whole.lods(_).indexCount) :+ 0)
      assert(chain.init.forall(_.vertexOffset == pooled.firstVertex))
      assert(geometry.vertexNumbers.taken == part.positions.size + whole.positions.size && part.positions.size < whole.positions.size / 5)
    }
  }

  deviceTest("a full pool refuses a mesh by name with numbers, and takes nothing for it") {
    withPool { geometry =>
      geometry.versionNumbers.take(geometry.versionNumbers.limit - 3)
      val refused = intercept[SceneLimitException](geometry.take(TestParts.mesh(new Random(1), "the last straw", lods = 3)))
      assert(refused.what == "mesh 'the last straw'" && refused.bytes == 50 * 28 + 59 * 4 + 8 * 16)
      assert(refused.getMessage == "mesh 'the last straw' takes 1764 bytes and does not fit: 8 records of versions in a row, and at most 2 are free so, " +
        "of 524288 524286 are taken. Close models that are not needed")
      assert(geometry.vertexNumbers.taken == 0 && geometry.wordNumbers.taken == 0)
      requireInPool(geometry, geometry.take(TestParts.mesh(new Random(1), "a small one", lods = 1)))
    }
  }

  deviceTest("a mesh that is a point has versions without an error") {
    withPool { geometry =>
      val source = TestParts.mesh(new Random(1), "point", lods = 1)
      val positions = PositionStream.allocate(source.positions.size)
      val point = new Mesh("point", positions, source.surface, hasTangents = false, colors = null, source.indices, ArraySeq(MeshLod(0, 27, error = 0)))
      assert(records(geometry.versions, geometry.take(point).firstVersion, 1).head.error == 0f)
    }
  }

  deviceTest("loaders take and give meshes, the same ones too, while lists run: each finds its own") {
    withPool { geometry =>
      val random = new Random(1)
      val meshes = ArraySeq.tabulate(12)(i => TestParts.mesh(random, s"$i", random.between(3, 500), isColored = i % 2 == 0))
      val loaders = for (seed <- 0 until 4) yield {
        val kept = ArrayBuffer[PooledMesh]()
        val choice = new Random(seed)
        (kept = kept, thread = new VulkanTestThread(s"loader $seed")({
          for (_ <- 0 until 300) {
            kept += geometry.take(meshes(choice.nextInt(meshes.size)))
            if (kept.size > 4) geometry.give(kept.remove(choice.nextInt(kept.size)))
          }
        }))
      }
      while (loaders.exists(_.thread.thread.isAlive)) device.queue.run("test/frame")(geometry.complete(_)).await()
      loaders.foreach(_.thread.join())
      loaders.flatMap(_.kept).distinct.foreach(requireInPool(geometry, _))
    }
  }
}
