package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.{ImportSettings, ModelImport}
import me.kright.prostor.model.{LinearColor, Material, Mesh, Model, Placement}
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer
import scala.util.{Random, Using}

/** What pieces of meshes save and cost, off and on by turns: MSAA 4, 1280×800, without validation. The first argument is a part of the name of a device, the
 * others are names of what is measured, all if there are none: `near`, `many`, `price`, `sizes`, `mixed`, `least`. */
object MeshletsBenchmark {
  private val rounds = 300
  private val ways = ArraySeq((pieces = false, skips = false), (pieces = true, skips = false), (pieces = false, skips = true), (pieces = true, skips = true))

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("meshlets", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)

    def isAsked(name: String): Boolean = args.length < 2 || args.drop(1).contains(name)

    for (card <- instance.devices if card.name.contains(args(0))) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, VulkanNeeds(), card))
      println(s"$device, medians in ms: culling + depth + colour = all")
      Using.resource(Arena.ofShared()) { arena =>
        given Arena = arena
        if (isAsked("near")) {
          measure(glsl, "a rock of 2 million triangles near the eye", cut(SwitchShapes.lumps(rings = 700)), stone, FlatArray.from(ArraySeq(TestScenes.at(0.3, 0, 1.6))))
        }
        val rock = SwitchShapes.lumps(rings = 72)
        val prepared = cut(rock)
        if (isAsked("many")) {
          measure(glsl, "900 rocks of 20 thousand, the finest versions", prepared, stone, field(900, step = 3))
          measure(glsl, "10 000 rocks, versions by their errors", prepared, stone, field(10_000, step = 3), lods = new LodByError(pixels = 1))
        }
        if (isAsked("price")) {
          measure(glsl, "20 walls of 100 thousand, all in view", cut(TestShapes.wall(2, cells = 224)), stone.copy(doubleSided = true), FlatArray.from(ArraySeq.tabulate(20) { i =>
            TestScenes.at(2.2 * (i % 5 - 2), 2.2 * (i / 5 - 1.5), 12)
          }))
        }
        if (isAsked("sizes")) for (triangles <- ArraySeq(32, 64, 124)) {
          measure(glsl, s"900 rocks of 20 thousand, pieces of $triangles that follow a curve", TestMeshlets.cut(rock, triangles), stone, field(900, step = 3))
        }
        if (isAsked("mixed")) for (least <- ArraySeq(2, 16, 32, 64, 128)) {
          measure(glsl, s"10 000 rocks, versions by their errors, those of $least pieces and more go by them", prepared, stone, field(10_000, step = 3), least, new LodByError(pixels = 1))
        }
        if (isAsked("least")) for (rings <- ArraySeq(6, 9, 13, 18, 26)) {
          val small = cut(SwitchShapes.lumps(rings))
          measure(glsl, s"rocks of ${small.meshlets.nn.count(0)} pieces", small, stone, field(1_600_000 / small.lods(0).indexCount * 3, step = 2.5), least = 1)
        }
      }
    }
  }

  private val stone = Material("stone", baseColor = LinearColor(0.35, 0.33, 0.3), roughness = 0.8)

  /** as the import does */
  private def cut(mesh: Mesh)(using Arena): Mesh = {
    val made = ModelImport.prepare(Model(mesh, stone), _.run(), ImportSettings(compress = false, meshlets = true)).root.parts(0).mesh
    println(f"$made: ${made.lods(0).indexCount / 3} triangles, ${made.lods(0).indexCount / 3.0 / made.meshlets.nn.count(0)}%.0f a piece")
    made
  }

  private def measure(glsl: ShaderCompiler, name: String, mesh: Mesh, material: Material, places: FlatArray[Placement], least: Int = SceneSizes.leastMeshlets, lods: LodRule[?] = new OneVersion(0))
                     (using device: VulkanDevice): Unit = withScope { scope =>
    val sun = DirectionalLight(Pga3dVector(0.4, 0.8, -0.45).normalizedByNorm, Illuminance(60_000, 56_000, 50_000))
    val environment = new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), sun)
    val scene = scope(new Scene(glsl, environment, HdrPicture.formats(), lods, leastMeshlets = least, hasMeshlets = true))
    scene.add(scene.load(Model(mesh, material)), places)
    val picture = scope(new HdrPicture("bench", 1280, 800))
    val viewpoint = TestStreet.oneDisplay(Pga3dTranslator.addVector(Pga3dVector(0, 0, 0)).toMotor, 1280, 800)

    val times = ArraySeq.fill(ways.size)(ArrayBuffer[(Double, Double, Double)]())
    val passes = ArraySeq.fill(ways.size)(mutable.LinkedHashMap[String, ArrayBuffer[Double]]())
    val drawn = new Array[String](ways.size)
    // in turn, for the clocks of a device change. The last of four frames counts: of what is covered the first knows nothing, so the second lays the depth of all
    for (_ <- 0 until rounds; (way, i) <- ways.zipWithIndex; isWarm <- ArraySeq(false, false, false, true)) {
      scene.cullsMeshlets = way.pieces
      scene.skipsCovered = way.skips
      val list = device.queue.begin("frame")
      val seen = scene.select(list, viewpoint)
      scene.opaque(list, scene.prepass(list, seen, picture))
      list.end()
      device.queue.submit(list).await()
      if (isWarm) {
        if (drawn(i) == null) {
          val counts = Using.resource(scene.count(viewpoint, picture))(_.await()).displays(0)
          drawn(i) = f"${counts.triangles / 1e6}%.2f million triangles in ${counts.draws} commands"
        }
        val record = list.record
        val rows = (0 until record.rowCount).map(row => (record.labelOf(row), record.gpuNsOf(row) / 1e6))
        val depth = rows.filter(_._1.contains("depth_")).map(_._2).sum
        val colour = rows.filter(_._1.endsWith("color_over_depth")).map(_._2).sum
        times(i) += ((rows.map(_._2).sum - depth - colour, depth, colour))
        // a pass may run twice a frame
        for (label <- rows.map(_._1).distinct) passes(i).getOrElseUpdate(label, ArrayBuffer()) += rows.filter(_._1 == label).map(_._2).sum
      }
    }
    println(name)
    for ((way, i) <- ways.zipWithIndex) {
      val of = times(i)
      println(f"  ${if (way.pieces) "pieces" else "whole "}${if (way.skips) ", skips covered" else ""}: ${median(of.map(_._1))}%.3f + ${median(of.map(_._2))}%.3f + ${median(of.map(_._3))}%.3f = " +
        f"${median(of.map(t => t._1 + t._2 + t._3))}%.3f; ${drawn(i)}")
    }
    for ((way, i) <- ways.zipWithIndex) println(s"  passes, ${if (way.pieces) "pieces" else "whole"}${if (way.skips) ", skips covered" else ""}: ${passes(i).map((label, ms) => f"$label ${median(ms) * 1000}%.0f us").mkString(", ")}")
  }

  /** rows that go away from the eye, a little aside of each other */
  private def field(count: Int, step: Double): FlatArray[Placement] = {
    val random = new Random(1)
    val side = Math.sqrt(count).toInt
    FlatArray.from(ArraySeq.tabulate(side * side) { i =>
      TestScenes.at(step * (i % side - side / 2 + random.between(-0.3, 0.3)), random.between(-1.0, 1.0), step * (i / side + 1.5))
    })
  }

  private def median(times: ArrayBuffer[Double]): Double = times.takeRight(times.size / 2).sorted.apply(times.size / 4)
}
