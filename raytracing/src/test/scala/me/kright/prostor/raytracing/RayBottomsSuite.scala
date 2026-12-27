package me.kright.prostor.raytracing

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dTriangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.model.{Material, Mesh, Model, Placement}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{Affine3x4, GpuArray, UInt}

import java.lang.foreign.MemorySegment
import scala.collection.immutable.ArraySeq
import scala.util.Random

class RayBottomsSuite extends SceneSuite, VulkanRays {
  private val unmoved = Affine3x4(1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0)
  private val lookout = looking(Pga3dPoint(0, 0, -5), width = 64, height = 40)

  private final class Bench(val scope: CloseableScope)(using VulkanDevice) {
    val scene: Scene = scope(new Scene(glsl, daylight, me.kright.prostor.view.HdrPicture.formats(), new OneVersion(0), ArraySeq.empty, small))
    val builder: VulkanStructureBuilder = scope(new VulkanStructureBuilder("rays/builder"))
    val bottoms: RayBottoms = scope(new RayBottoms(scene.tables.geometry, builder))

    var budget = 130_000

    def pooled(mesh: Mesh): (model: SceneModel, mesh: PooledMesh) = {
      val model = scene.load(Model(mesh, Material("plain")))
      val node = scene.add(model, TestScenes.at(0, 0, 0))
      val found = node.parts(0).mesh
      scene.remove(node)
      (model, found)
    }

    def record(list: VulkanCommandList)(ask: => Unit): Unit = {
      val seen = scene.select(list, lookout)
      ask
      bottoms.build(list, seen.buffers, budget)
    }

    def frame(ask: => Unit = ()): Unit = device.queue.run("test/frame")(record(_)(ask)).await()

    def structures: Seq[VulkanStructure] = device.lifetimes.live.collect { case structure: VulkanStructure if structure.kind == VulkanStructureKind.Triangles => structure }

    def isThere(version: Int): Boolean = bottoms.table(version).bits != 0

    /** where rays along z meet the thing of this version, by a structure of instances of its own */
    def depths(version: Int, rays: Seq[(Double, Double)]): Seq[Float] = withScope { scope =>
      val memory = scope(new VulkanStructureMemory("test/memory"))
      val top = scope(VulkanStructure.ofInstances("test/top", memory, 1))
      val instances = scope(new VulkanBuffer[VulkanStructureInstance]("test/instances", 1))
      val asked = scope(new VulkanBuffer[TestRay]("test/asked", rays.size))
      val hits = scope(new VulkanBuffer[TestHit]("test/hits", rays.size))
      val readback = scope(new VulkanReadback("test/readback", hits.all.bytes))
      val program = scope(rayProgram())
      device.uploads.write(instances.all)(_ => VulkanStructureInstance(unmoved, UInt(0xff << 24), UInt(0), bottoms.table(version)))
      device.uploads.write(asked.all)(i => TestRay(Pga3dVector(rays(i)._1, rays(i)._2, -100), 200f, Pga3dVector(0, 0, 1)))
      device.queue.run("test/trace") { list =>
        list.build("top", builder)(_.instances(top, instances, 1))
        list.writes(hits).compute("trace") { compute =>
          compute.bind(program)
          compute.push(RayPush(asked.address, hits.output, top.address, rays.size))
          compute.dispatch(VulkanGlslSuite.groups(rays.size), 1, 1)
        }
        list.read(hits.all, readback)
      }
      val found = GpuArray[TestHit](readback.await())
      rays.indices.map(i => if (found(i).metres < 0) Float.NaN else found(i).metres - 100)
    }
  }

  private def withBench(body: Bench => Unit)(using VulkanDevice): Unit = withScope(scope => body(new Bench(scope)))

  private def stampsOf(stamps: (Int, Int)*): MemorySegment = {
    val ofVersions = new Array[Int](1000)
    for ((version, stamp) <- stamps) ofVersions(version) = stamp
    val memory = arena.allocate(ofVersions.length * 4L, 4)
    MemorySegment.copy(ofVersions, 0, memory, java.lang.foreign.ValueLayout.JAVA_INT, 0L, ofVersions.length)
    memory
  }

  /** the nearest along z, NaN for none; `margin` is how near an edge the ray is */
  private def nearest(triangles: Seq[Pga3dTriangle], x: Double, y: Double): (z: Float, margin: Double) = {
    var (z, margin) = (Double.PositiveInfinity, Double.PositiveInfinity)
    for (triangle <- triangles) {
      val (a, b, c) = (triangle.a, triangle.b, triangle.c)
      val area = (b.x - a.x) * (c.y - a.y) - (c.x - a.x) * (b.y - a.y)
      val ofB = ((x - a.x) * (c.y - a.y) - (c.x - a.x) * (y - a.y)) / area
      val ofC = ((b.x - a.x) * (y - a.y) - (x - a.x) * (b.y - a.y)) / area
      val least = Math.min(Math.min(ofB, ofC), 1 - ofB - ofC)
      margin = Math.min(margin, Math.abs(least))
      if (least >= 0) z = Math.min(z, a.z + ofB * (b.z - a.z) + ofC * (c.z - a.z))
    }
    (if (z.isInfinite) Float.NaN else z.toFloat, margin)
  }

  deviceTest("rays meet the triangles of the very lod that was asked for, of both widths of indices, as it is built and after it is copied") {
    withBench { bench =>
      val random = new Random(1)
      val meshes = Seq(50, 70_000, 300).map(count => TestParts.mesh(random, s"soup $count", count, triangleCount = 81, lods = 4))
      val pooled = meshes.map(bench.pooled(_).mesh)
      bench.frame()
      bench.frame(for (mesh <- pooled; lod <- 0 until 4) bench.bottoms.ask(mesh.chainOf(lod)))

      def requireRight(): Unit = for (mesh <- pooled; lod <- 0 until 4) {
        val triangles = {
          val ofLod = mesh.mesh.triangles(lod)
          (0 until ofLod.size).map(ofLod(_))
        }
        val rays = Seq.fill(200)((random.between(-3.0, 3.0), random.between(-3.0, 3.0)))
        assert(bench.bottoms.table(mesh.chainOf(lod)) == bench.bottoms.table(mesh.firstVersion + lod))
        for (((x, y), found) <- rays.zip(bench.depths(mesh.firstVersion + lod, rays))) {
          val expected = nearest(triangles, x, y)
          if (expected.margin > 1e-4) assert(found.isNaN == expected.z.isNaN && !(Math.abs(found - expected.z) > 1e-3), s"${mesh.mesh}, lod $lod at ($x, $y)")
        }
      }

      val asBuilt = bench.bottoms.bytes
      assert(bench.bottoms.count == 12)
      requireRight()
      bench.frame()
      bench.frame()
      if (device.physical.discrete) assert(bench.bottoms.bytes < asBuilt)
      requireRight()
    }
  }

  deviceTest("all that is asked for is there after as many frames as the budget says, the coarse ones first, and no frame builds more") {
    withBench { bench =>
      val random = new Random(1)
      val pooled = Seq.fill(60)(bench.pooled(TestParts.mesh(random, "soup", 200, triangleCount = random.between(10, 900) * 3, lods = 1)).mesh)
      def costOf(mesh: PooledMesh): Int = mesh.mesh.lods(0).indexCount / 3 + RayBottoms.trianglesOfOne

      bench.frame()
      bench.budget = 30_000
      var isFirst = true
      var frames = 0
      while (isFirst || bench.bottoms.pending > 0) {
        val before = pooled.filter(mesh => bench.isThere(mesh.firstVersion))
        bench.frame(if (isFirst) pooled.foreach(mesh => bench.bottoms.ask(mesh.firstVersion)))
        isFirst = false
        frames += 1
        val now = pooled.filter(mesh => bench.isThere(mesh.firstVersion))
        assert(now.size > before.size && now.map(costOf).sum - before.map(costOf).sum <= 30_000)
        val left = pooled.filterNot(now.contains)
        assert(left.isEmpty || now.map(costOf).max <= left.map(costOf).min)
      }
      assert(frames <= pooled.map(costOf).sum / (30_000 - pooled.map(costOf).max) + 1)
      assert(pooled.forall(mesh => bench.isThere(mesh.firstVersion)))

      bench.budget = 1
      val large = bench.pooled(TestParts.mesh(random, "large", 200, triangleCount = 9000, lods = 2)).mesh
      bench.frame()
      bench.frame(for (lod <- 0 to 1) bench.bottoms.ask(large.firstVersion + lod))
      assert(bench.isThere(large.firstVersion + 1) && !bench.isThere(large.firstVersion), "one goes alone, whatever its size")
      bench.frame()
      assert(bench.isThere(large.firstVersion))
    }
  }

  deviceTest("what nobody asks for is freed, and so is what has left the scene; the bytes are those of all structures") {
    withBench { bench =>
      val random = new Random(1)
      val all = Seq.fill(20)(bench.pooled(TestParts.mesh(random, "soup", 100, triangleCount = 270, lods = 3)))
      val meshes = all.map(_.mesh)
      def requireBytes(count: Int): Unit = {
        assert(bench.bottoms.count == count)
        assert(bench.bottoms.bytes == bench.structures.map(_.bytes).sum && bench.structures.size == count)
      }

      bench.frame()
      bench.budget = 1_000_000
      bench.frame(for (mesh <- meshes; lod <- 0 until 3) bench.bottoms.ask(mesh.firstVersion + lod))
      requireBytes(60)
      for (_ <- 0 until 3) bench.frame()
      requireBytes(60)

      val stamps = meshes.zipWithIndex.map((mesh, i) => (if (i % 2 == 0) mesh.chainOf(1) else mesh.firstVersion + 1, 100 + i)).to(ArraySeq)
      bench.bottoms.forget(stampsOf(stamps*), since = 110)
      bench.frame()
      requireBytes(10)
      for ((mesh, i) <- meshes.zipWithIndex; lod <- 0 until 3) assert(bench.isThere(mesh.chainOf(lod)) == (lod == 1 && i >= 10))

      val leaving = all(19)
      leaving.model.close()
      bench.frame()
      requireBytes(9)
      // its numbers are free when the lists before are done
      for (_ <- 0 until 3) bench.frame()
      device.queue.flush()
      val heir = bench.pooled(TestParts.mesh(random, "heir", 100, triangleCount = 27, lods = 3)).mesh
      assert(heir.firstVersion == leaving.mesh.firstVersion && !bench.isThere(heir.firstVersion + 1))
      bench.frame()
      bench.frame(bench.bottoms.ask(heir.firstVersion + 1))
      requireBytes(10)
      assert(bench.isThere(heir.firstVersion + 1))
    }
  }

  deviceTest("versions come and go under a mesh: one that is not there has the structure of the one drawn for it, those that stay are not built again") {
    withBench { bench =>
      val whole = LeveledShapes.ball()
      val first = LeveledShapes.from(2, whole)
      val (model, mesh) = bench.pooled(first)
      val rays = Seq.tabulate(60)(i => (0.9 * Math.cos(i), 0.015 * i * Math.sin(i)))
      def become(from: Int): Unit = bench.scene.change(bench.scene.loadLevels(model, ArraySeq((of = first, now = LeveledShapes.from(from, whole))), ArraySeq.empty))
      def address(lod: Int): Long = {
        assert(bench.bottoms.table(mesh.firstVersion + lod) == bench.bottoms.table(mesh.chainOf(lod)))
        bench.bottoms.table(mesh.firstVersion + lod).bits
      }
      def requireRight(lods: Int*): Unit = for (lod <- lods) {
        val drawn = whole.triangles(Math.max(lod, mesh.firstLod))
        for (((x, y), found) <- rays.zip(bench.depths(mesh.firstVersion + lod, rays))) {
          val expected = nearest((0 until drawn.size).map(drawn(_)), x, y)
          if (expected.margin > 1e-4) assert(found.isNaN == expected.z.isNaN && !(Math.abs(found - expected.z) > 1e-3), s"lod $lod at ($x, $y)")
        }
      }
      def settle(asked: Int*): Unit = for (_ <- 0 until 4) {
        bench.frame(asked.foreach(lod => bench.bottoms.ask(mesh.chainOf(lod))))
        bench.bottoms.forget(stampsOf(asked.map(lod => (mesh.chainOf(lod), 1))*), since = 1)
      }

      bench.frame()
      settle(0, 1)
      assert(bench.bottoms.count == 1 && bench.bottoms.pending == 0 && address(0) == address(2) && address(1) == address(2) && address(3) == 0)
      requireRight(0, 1, 2)

      val ofCoarse = address(2)
      become(from = 0)
      bench.frame()
      assert(address(0) == 0 && address(1) == 0 && address(2) == ofCoarse)
      settle(0, 1, 2)
      assert(bench.bottoms.count == 3 && address(2) == ofCoarse && Set(address(0), address(1), address(2)).size == 3)
      requireRight(0, 1, 2)

      become(from = 1)
      bench.frame()
      assert(bench.bottoms.count == 2 && address(0) == address(1) && address(1) != 0 && address(2) == ofCoarse)
      requireRight(0, 1, 2)
      settle(0)
      assert(bench.bottoms.count == 1 && address(0) == address(1) && address(2) == 0)

      become(from = 3)
      bench.frame()
      assert(bench.bottoms.count == 0 && bench.structures.isEmpty && bench.bottoms.bytes == 0)
      bench.bottoms.ask(mesh.firstVersion)
      become(from = 2)
      settle(0)
      assert(bench.bottoms.count == 1 && address(0) == address(2))
      requireRight(0)
      model.close()
      settle()
      assert(bench.bottoms.count == 0 && bench.structures.isEmpty)
    }
  }

  deviceTest("a list that is given up leaves what was before: what it has built is asked for again, what it has copied is copied by another") {
    withBench { bench =>
      val random = new Random(1)
      val mesh = bench.pooled(TestParts.mesh(random, "soup", 100, triangleCount = 270, lods = 1)).mesh
      val rays = Seq.fill(50)((random.between(-2.0, 2.0), random.between(-2.0, 2.0)))
      def giveUp(): Unit = intercept[IllegalStateException](device.queue.run("test/given up") { list =>
        bench.record(list)(())
        throw new IllegalStateException("nobody wants it")
      })

      bench.frame()
      bench.bottoms.ask(mesh.firstVersion)
      giveUp()
      assert(!bench.isThere(mesh.firstVersion) && bench.bottoms.pending == 1 && bench.bottoms.bytes == 0)
      bench.frame()
      val built = bench.bottoms.table(mesh.firstVersion)
      val expected = bench.depths(mesh.firstVersion, rays)
      assert(expected.exists(!_.isNaN))

      val bytes = bench.bottoms.bytes
      giveUp()
      assert(bench.bottoms.table(mesh.firstVersion) == built && bench.bottoms.bytes == bytes)
      assert(bench.depths(mesh.firstVersion, rays).map(_.toString) == expected.map(_.toString))
      bench.frame()
      bench.frame()
      assert(!device.physical.discrete || bench.bottoms.bytes < bytes)
      assert(bench.depths(mesh.firstVersion, rays).map(_.toString) == expected.map(_.toString))
    }
  }

  /** what rays along z meet of triangles whose corners have moved */
  private def requireMet(bench: Bench, version: Int, mesh: Mesh, lod: Int, random: Random)(placeOf: Int => Pga3dPoint): Unit = {
    val range = mesh.lods(lod)
    val triangles = (0 until range.indexCount by 3).map { i =>
      Pga3dTriangle(placeOf(mesh.indices(range.firstIndex + i)), placeOf(mesh.indices(range.firstIndex + i + 1)), placeOf(mesh.indices(range.firstIndex + i + 2)))
    }
    val rays = Seq.fill(200)((random.between(-3.0, 3.0), random.between(-3.0, 3.0)))
    val hits = for (((x, y), found) <- rays.zip(bench.depths(version, rays))) yield {
      val expected = nearest(triangles, x, y)
      if (expected.margin > 1e-3) assert(found.isNaN == expected.z.isNaN && !(Math.abs(found - expected.z) > 2e-3), s"$mesh, lod $lod at ($x, $y)")
      !found.isNaN
    }
    assert(hits.count(identity) > 20)
  }

  private def bracketsOf(bench: Bench)(using VulkanDevice): Seq[String] = {
    val list = device.queue.record("test/frame")(bench.record(_)(()))
    val labels = (0 until list.record.rowCount).map(list.record.labelOf)
    device.queue.submit(list).await()
    labels
  }

  deviceTest("rays meet a mesh that bends where it is now: its structure is refitted once for a pose, in its place, and again if the list was given up") {
    withBench { bench =>
      val random = new Random(1)
      val soup = TestParts.mesh(random, "soup", 300, triangleCount = 270, lods = 2)
      val mesh = soup.onBones(0, 1)(point => 0.5 + point.x / 6)
      val scene = bench.scene
      val model = scene.load(Model(mesh, Material("plain")))
      val pooled = scene.add(model, TestScenes.at(0, 0, 0)).parts(0).mesh
      val bones = FlatArray.from(ArraySeq(Placement.id, Placement.id))

      def bend(i: Int): Unit = {
        bones(1) = Placement.at(0.2 * i, 0.1 * i, 0.5, yaw = 0.3 * i)
        scene.bend(model, bones)
      }

      def requireRight(): Unit = for (lod <- 0 to 1) {
        val expected = new BoneBlend(mesh, bones)
        requireMet(bench, pooled.firstVersion + lod, mesh, lod, random)(expected.position)
      }

      bench.frame()
      bench.frame(for (lod <- 0 to 1) bench.bottoms.ask(pooled.firstVersion + lod))
      requireRight()
      val address = bench.bottoms.table(pooled.firstVersion)
      val bytes = bench.bottoms.bytes
      for (i <- 1 to 3) {
        bend(i)
        assert(bracketsOf(bench).count(_ == "rays/refits") == 1)
        requireRight()
        assert(!bracketsOf(bench).contains("rays/refits"), "the pose is the same")
      }

      bend(4)
      device.queue.record("test/given up")(bench.record(_)(())).close()
      assert(bracketsOf(bench).contains("rays/refits"))
      requireRight()

      // bent by a list without rays, so the one that is given up has nothing but the refit
      bend(5)
      device.queue.run("test/bent")(list => scene.select(list, lookout)).await()
      device.queue.record("test/given up")(bench.record(_)(())).close()
      assert(bracketsOf(bench).contains("rays/refits"))
      requireRight()
      assert(bench.bottoms.table(pooled.firstVersion) == address && bench.bottoms.bytes == bytes && bench.bottoms.count == 2)
      model.close()
      bench.frame()
      assert(bench.bottoms.count == 0 && bench.bottoms.bytes == 0)
    }
  }

  deviceTest("rays meet a live mesh where its vertices are now") {
    withBench { bench =>
      val random = new Random(1)
      val live = bench.scope(bench.scene.live(TestParts.mesh(random, "soup", 300, triangleCount = 270, lods = 1), Material("plain"), TestScenes.at(0, 0, 0)))
      val pooled = live.node.parts(0).mesh
      bench.frame()
      bench.frame(bench.bottoms.ask(pooled.firstVersion))
      for (_ <- 0 until 3) {
        for (i <- 0 until live.positions.size) live.positions(i) = live.positions(i) + Pga3dVector(0.2, 0.1, -0.3)
        bench.scene.update(live)
        bench.frame()
        requireMet(bench, pooled.firstVersion, pooled.mesh, lod = 0, random)(live.positions(_))
      }
    }
  }
}
