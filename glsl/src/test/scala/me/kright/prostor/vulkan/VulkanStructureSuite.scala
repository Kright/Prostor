package me.kright.prostor.vulkan

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq
import scala.util.Random

class VulkanStructureSuite extends VulkanRays {
  /** a hill of `side`² quads over x and z from 0 to `side`, its vertices after `skipped` others and its indices after three */
  private final class Hill(scope: CloseableScope, val side: Int, indexType: VulkanIndexType, skipped: Int)(using VulkanDevice) {
    val vertices: Int = (side + 1) * (side + 1)
    val triangles: Int = side * side * 2
    val positions: VulkanBuffer[FloatPoint] = scope(new VulkanBuffer[FloatPoint]("hill/positions", skipped + vertices))
    val indices: VulkanIndexBuffer = scope(new VulkanIndexBuffer("hill/indices", indexType, 3 + triangles * 3))

    device.uploads.write(positions.all) { i =>
      val (x, z) = ((i - skipped) % (side + 1), (i - skipped) / (side + 1))
      if (i < skipped) FloatPoint(1e6f, 1e6f, 1e6f) else FloatPoint(x.toFloat, height(x, z).toFloat, z.toFloat)
    }
    device.uploads.write(indices.all)(ArraySeq(0, 0, 0) ++ (for {
      z <- 0 until side
      x <- 0 until side
      corner = z * (side + 1) + x
      index <- Seq(corner, corner + side + 1, corner + 1, corner + 1, corner + side + 1, corner + side + 2)
    } yield index))

    def height(x: Int, z: Int): Double = Math.sin(x * 0.7) + Math.cos(z * 0.9)

    /** where a vertical line meets it */
    def heightAt(x: Double, z: Double): Double = {
      val (cellX, cellZ) = (x.toInt, z.toInt)
      val (u, v) = (x - cellX, z - cellZ)
      if (u + v < 1) height(cellX, cellZ) * (1 - u - v) + height(cellX + 1, cellZ) * u + height(cellX, cellZ + 1) * v
      else height(cellX + 1, cellZ + 1) * (u + v - 1) + height(cellX + 1, cellZ) * (1 - v) + height(cellX, cellZ + 1) * (1 - u)
    }

    def triangleAt(x: Double, z: Double): Int = (z.toInt * side + x.toInt) * 2 + (if (x - x.toInt + z - z.toInt < 1) 0 else 1)

    def structure(memory: VulkanStructureMemory): VulkanStructure = scope(VulkanStructure.ofTriangles("hill/structure", memory, triangles, vertices, indexType))

    def build(builder: VulkanStructureBuilder, into: VulkanStructure): Unit =
      builder.triangles(into, positions, firstVertex = skipped, vertices, indices.slice(3, triangles * 3))
  }

  private final class Bench(scope: CloseableScope)(using VulkanDevice) {
    val memory: VulkanStructureMemory = scope(new VulkanStructureMemory("rays/memory"))
    val builder: VulkanStructureBuilder = scope(new VulkanStructureBuilder("rays/builder"))
    private val program = scope(rayProgram())

    def top(most: Int): VulkanStructure = scope(VulkanStructure.ofInstances("rays/top", memory, most))

    def instances(all: VulkanStructureInstance*): VulkanBuffer[VulkanStructureInstance] = {
      val made = scope(new VulkanBuffer[VulkanStructureInstance]("rays/instances", all.size))
      device.uploads.write(made.all)(all(_))
      made
    }

    def trace(through: VulkanStructure, rays: Seq[TestRay]): Seq[TestHit] = withScope { scope =>
      val asked = scope(new VulkanBuffer[TestRay]("rays/asked", rays.size))
      val hits = scope(new VulkanBuffer[TestHit]("rays/hits", rays.size))
      val readback = scope(new VulkanReadback("rays/readback", hits.all.bytes))
      device.uploads.write(asked.all)(rays(_))
      device.queue.run("rays") { list =>
        list.writes(hits).compute("trace") { compute =>
          compute.bind(program)
          compute.push(RayPush(asked.address, hits.output, through.address, rays.size))
          compute.dispatch(VulkanGlslSuite.groups(rays.size), 1, 1)
        }
        list.read(hits.all, readback)
      }
      val seen = GpuArray[TestHit](readback.await())
      rays.indices.map(seen(_))
    }
  }

  private def down(x: Double, z: Double): TestRay = TestRay(Pga3dVector(x, 10, z), 100f, Pga3dVector(0, -1, 0))

  private def randomPlaces(count: Int, side: Int): Seq[(Double, Double)] = {
    val random = new Random(42)
    Seq.fill(count)((random.nextDouble() * side, random.nextDouble() * side))
  }

  for (indexType <- VulkanIndexType.values) deviceTest(s"rays meet the triangles of a mesh of $indexType indices where they are, and nothing beside it") {
    withScope { scope =>
      val hill = new Hill(scope, side = 40, indexType, skipped = 100)
      val bench = new Bench(scope)
      val bottom = hill.structure(bench.memory)
      val top = bench.top(1)
      val instances = bench.instances(instanceAt(0, 0, 0, index = 7, bottom))
      device.queue.run("build") { list =>
        list.build("hill", bench.builder)(hill.build(_, bottom))
        list.build("top", bench.builder)(_.instances(top, instances, 1))
      }

      val places = randomPlaces(500, hill.side)
      for (((x, z), hit) <- places.zip(bench.trace(top, places.map(down)))) {
        assert(hit.thing == 7 && Math.abs(hit.metres - (10 - hill.heightAt(x, z))) < 1e-3, s"($x, $z)")
        assert(hit.triangle == hill.triangleAt(x, z), s"($x, $z)")
      }
      assert(bench.trace(top, Seq(down(-1, 3), down(41, 3), down(3, 41))).forall(_.metres == -1f))
    }
  }

  deviceTest("a smaller copy gives the same hits after the structure it was made of is closed") {
    withScope { scope =>
      val hill = new Hill(scope, side = 60, VulkanIndexType.UInt32, skipped = 0)
      val bench = new Bench(scope)
      val (first, second) = (bench.top(1), bench.top(1))
      val sizes = scope(new VulkanStructureSizes("rays/sizes", 4))
      val rays = randomPlaces(500, hill.side).map(down)

      val built = VulkanStructure.ofTriangles("hill/built", bench.memory, hill.triangles, hill.vertices, VulkanIndexType.UInt32)
      val before = try {
        val ofBuilt = bench.instances(instanceAt(0, 0, 0, index = 0, built))
        device.queue.run("build") { list =>
          list.build("hill", bench.builder)(hill.build(_, built))
          list.build("sizes", bench.builder) { build =>
            build.askSmaller(built, sizes, place = 3)
            assert(intercept[IllegalArgumentException](build.askSmaller(first, sizes, place = 0)).getMessage.nn.contains("is asked how small its copy will be"))
          }
          list.build("top", bench.builder)(_.instances(first, ofBuilt, 1))
        }.await()
        val copied = scope(VulkanStructure.ofCopy("hill/copied", bench.memory, sizes(3)))
        info(s"${built.bytes / hill.triangles} bytes a triangle, ${copied.bytes / hill.triangles} in the copy")
        val ofCopied = bench.instances(instanceAt(0, 0, 0, index = 0, copied))
        device.queue.run("copy") { list =>
          list.build("copy", bench.builder)(_.copySmaller(built, copied))
          list.build("top", bench.builder)(_.instances(second, ofCopied, 1))
        }
        assert(copied.bytes <= built.bytes)
        if (device.physical.discrete) assert(copied.bytes * 2 < built.bytes)
        bench.trace(first, rays)
      } finally built.close()
      device.queue.flush().await()

      assert(before.forall(_.metres > 0) && bench.trace(second, rays) == before)
    }
  }

  deviceTest("instances written by a shader are built after `reads`, and the same structure again shows where they are now") {
    withScope { scope =>
      val hill = new Hill(scope, side = 4, VulkanIndexType.UInt16, skipped = 0)
      val bench = new Bench(scope)
      val bottom = hill.structure(bench.memory)
      val top = bench.top(16)
      val instances = scope(new VulkanBuffer[VulkanStructureInstance]("rays/instances", 16))
      val places = scope(computeProgram(pushing[InstancePush](
        """if (i >= 16) return;
          |  push.instances.at[i] = VulkanStructureInstance(mat3x4(vec4(1, 0, 0, i * 10), vec4(0, 1, 0, 0), vec4(0, 0, 1, 0)),
          |    uint(i) | 0xffu << 24, 0u, i < push.count ? push.structure : uvec2(0));""".stripMargin)))

      def things(count: Int): Seq[Int] = {
        device.queue.run("instances") { list =>
          list.writes(instances).compute("place") { compute =>
            compute.bind(places)
            compute.push(InstancePush(bottom.address, instances.output, count))
            compute.dispatch(1, 1, 1)
          }
          list.reads(instances).build("top", bench.builder)(_.instances(top, instances, 16))
        }
        bench.trace(top, (0 until 16).map(i => down(i * 10 + 1.3, 1.3))).map(_.thing)
      }

      device.queue.run("build")(_.build("hill", bench.builder)(hill.build(_, bottom)))
      assert(things(3) == (0 until 3) ++ Seq.fill(13)(-1))
      assert(things(16) == (0 until 16))
      assert(things(1) == 0 +: Seq.fill(15)(-1))

      val refused = intercept[IllegalStateException](device.queue.run("instances") { list =>
        list.writes(instances).compute("place") { compute =>
          compute.bind(places)
          compute.push(InstancePush(bottom.address, instances.output, 1))
          compute.dispatch(1, 1, 1)
        }
        list.build("top", bench.builder)(_.instances(top, instances, 16))
      })
      assert(refused.getMessage.contains("the instances of a structure is rays/instances, which a bracket of this list has written"))
      assert(things(2) == Seq(0, 1) ++ Seq.fill(14)(-1))
    }
  }

  deviceTest("a hundred structures of one bracket do not disturb one another") {
    withScope { scope =>
      val bench = new Bench(scope)
      val hills = (1 to 100).map(i => new Hill(scope, side = 1 + i % 13, VulkanIndexType.UInt16, skipped = i))
      val bottoms = hills.map(_.structure(bench.memory))
      val top = bench.top(100)
      val instances = bench.instances(bottoms.zipWithIndex.map((bottom, i) => instanceAt(i * 20, 0, 0, index = i, bottom))*)
      val list = device.queue.record("build") { list =>
        list.build("hills", bench.builder)(builder => hills.zip(bottoms).foreach((hill, bottom) => hill.build(builder, bottom)))
        list.build("top", bench.builder)(_.instances(top, instances, 100))
      }
      assert((0 until list.record.rowCount).map(row => (list.record.kindOf(row), list.record.labelOf(row))) ==
        Seq((VulkanRowKind.Build, "hills"), (VulkanRowKind.Build, "top")))
      device.queue.submit(list)

      val rays = hills.indices.map(i => down(i * 20 + hills(i).side - 0.4, hills(i).side - 0.3))
      for ((hit, i) <- bench.trace(top, rays).zipWithIndex) {
        val hill = hills(i)
        assert(hit.thing == i && hit.triangle == hill.triangles - 1)
        assert(Math.abs(hit.metres - (10 - hill.heightAt(hill.side - 0.4, hill.side - 0.3))) < 1e-3)
      }
    }
  }

  deviceTest("structures share blocks, a large one has its own, and empty blocks are given back but for one") {
    withScope { scope =>
      val memory = scope(new VulkanStructureMemory("rays/memory", blockBytes = 1 << 20))
      def made(triangles: Int): VulkanStructure = VulkanStructure.ofTriangles("rays/made", memory, triangles, 3, VulkanIndexType.UInt16)

      val small = Seq.fill(100)(made(10))
      val ofSmall = memory.allocatedBytes
      assert(memory.shape == "1 blocks of structures for rays" && ofSmall >= small.map(_.bytes).sum)
      assert(small.map(_.address.bits).distinct.size == 100)

      val large = made(100_000)
      assert(large.bytes > memory.blockBytes && memory.allocatedBytes >= ofSmall + large.bytes)
      large.close()
      small.foreach(_.close())
      device.lifetimes.collect()
      assert(memory.allocatedBytes == ofSmall)

      val last = made(10)
      memory.close()
      device.lifetimes.collect()
      assert(intercept[IllegalStateException](made(10)).getMessage.contains("rays/memory is closed"))
      last.close()
      device.lifetimes.collect()
      assert(memory.allocatedBytes == 0)
    }
  }

  deviceTest("a wrong use is refused by name") {
    withScope { scope =>
      val hill = new Hill(scope, side = 4, VulkanIndexType.UInt16, skipped = 0)
      val bench = new Bench(scope)
      val top = bench.top(2)
      val small = scope(VulkanStructure.ofTriangles("rays/small", bench.memory, most = 3, hill.vertices, VulkanIndexType.UInt16))
      val closed = VulkanStructure.ofTriangles("rays/closed", bench.memory, most = 32, hill.vertices, VulkanIndexType.UInt16)
      closed.close()

      def refusal(body: VulkanCommandList => Unit): String = intercept[RuntimeException](device.queue.run("refused")(body)).getMessage

      assert(refusal(_.build("hill", bench.builder)(hill.build(_, small))).contains("32 triangles are built into rays/small, a structure of 3 triangles"))
      assert(refusal(_.build("hill", bench.builder)(hill.build(_, top))).contains("32 triangles are built into rays/top, a structure of 2 instances"))
      assert(refusal(_.build("hill", bench.builder)(hill.build(_, closed))).contains("uses rays/closed, which is closed"))
      assert(refusal(_.build("hill", bench.builder)(_.triangles(small, hill.positions, 20, 6, hill.indices.slice(0, 9)))).contains("6 vertices from 20 of hill/positions, which has 25"))
      assert(refusal(_.build("hill", bench.builder)(_.refit(small, hill.positions, 0, hill.vertices, hill.indices.slice(0, 9)))).contains("rays/small is refitted, and it is"))
      assert(refusal(_.writes(hill.positions).build("hill", bench.builder)(_ => ())).contains("`writes` before the bracket \"hill\""))
      assert(intercept[IllegalStateException](hill.build(bench.builder, small)).getMessage.contains("rays/builder builds outside of its bracket"))
      assert(intercept[IllegalStateException] {
        val program = scope(rayProgram())
        device.queue.run("refused")(_.compute("trace") { compute =>
          compute.bind(program)
          compute.push(RayPush(GpuAddress(hill.positions.address.bits), GpuOutput(0L), closed.address, 1))
        })
      }.getMessage.contains("RayPush."))
    }
  }

  cardTest("a device without ray queries is told by the name of what it lacks, and its buffers and lists are as before") { card =>
    val device = new VulkanDevice(card.instance, VulkanNeeds(without = Set(VulkanFeature.RayQuery)), card)
    try {
      given VulkanDevice = device
      for (make <- Seq(() => new VulkanStructureMemory("rays/memory"), () => new VulkanStructureBuilder("rays/builder"), () => new VulkanStructureSizes("rays/sizes", 1))) {
        assert(intercept[VulkanException](make()).getMessage.endsWith(s"$card has no `rayQuery with accelerationStructure`, ask device.has(VulkanFeature.RayQuery) first"))
      }
      withScope { scope =>
        val numbers = scope(new VulkanBuffer[Int]("test/numbers", 3))
        device.uploads.write(numbers.all)(_ + 5)
        assert(VulkanTestData.read(numbers.all) == Seq(5, 6, 7))
      }
    } finally device.close()
  }
}
