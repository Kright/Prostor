package me.kright.prostor.light

import me.kright.gametools.pga3d.*
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.prostor.view.{Camera, HdrPicture, Viewpoint}
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.glsl.{GlslReplacement, ReplacingCompiler, ShadercCompiler}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.awt.image.BufferedImage
import java.io.File
import java.lang.foreign.Arena
import java.nio.file.Path
import java.util.stream.IntStream
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Shadows of the sun on a floor by each filter, beside those of 256 rays into its disc: errors, how unevenly they go when things move, and pictures into the
 * folder that is the first argument; the others are names of filters, or files to stand in place of `penumbra.glsl`. */
object PenumbraBenchmark {
  private val (columns, rows, frames) = (400, 250, 16)
  private val towards = Pga3dVector(0.62, 0.62, -0.62).normalizedByNorm
  private val up = Pga3dVector(0, 1, 0)

  /** @param from the corner of the patch of the floor that is looked at, @param step metres between its places */
  private final class Patch(val name: String, val casters: ArraySeq[Pga3dAABB], val from: Pga3dPoint, val step: Double, val isBoxed: Boolean) {
    def place(i: Int): Pga3dPoint = from + Pga3dVector((i % columns + 0.5) * step, 0, (i / columns + 0.5) * step)
  }

  private def box(x: Double, y: Double, z: Double, w: Double, h: Double, d: Double): Pga3dAABB = Pga3dAABB(Pga3dPoint(x, y, z), Pga3dPoint(x + w, y + h, z + d))

  private val patches: ArraySeq[Patch] = {
    val random = new Random(5)
    // what is at height h falls (-h, h) in x and z from where it stands
    val house = ArraySeq(box(10, 0, -14, 8, 10, 6), box(1.4, 0, 0.8, 0.08, 4, 0.08), box(3.4, 0, 0.6, 0.5, 0.6, 0.5))
    ArraySeq(
      new Patch("house", house, Pga3dPoint(-1.5, 0, 0.5), 0.012, isBoxed = false),
      new Patch("meeting", house, Pga3dPoint(-0.15, 0, 1.75), 0.002, isBoxed = false),
      new Patch("leaves", ArraySeq.fill(70) {
        val h = random.between(2.5, 6.0)
        box(random.between(-1.0, 3.0) + h, h, random.between(0.6, 3.2) - h, random.between(0.05, 0.12), 0.01, random.between(0.05, 0.12))
      }, Pga3dPoint(-1.5, 0, 0.5), 0.012, isBoxed = false),
      // spots of light smaller than the disc of the sun in a shadow
      new Patch("crown", ArraySeq.fill(1100) {
        val h = random.between(2.5, 6.0)
        box(random.between(-0.2, 1.8) + h, h, random.between(-0.2, 1.2) - h, random.between(0.05, 0.12), 0.01, random.between(0.05, 0.12))
      }, Pga3dPoint(0, 0, 0), 0.004, isBoxed = false),
      new Patch("cabin", ArraySeq(box(0.8, 0.5, -0.6, 0.06, 0.4, 0.06), box(0.5, 0.95, -1.2, 0.55, 0.02, 0.45), box(0.2, 0.25, 0.0, 0.5, 0.02, 0.02), box(0.45, 0.02, 0.1, 0.01, 0.25, 0.01), box(0.55, 0.0, 0.3, 0.06, 0.05, 0.06)),
        Pga3dPoint(-0.1, 0, 0.1), 0.002, isBoxed = true))
  }

  private val directions: Array[Pga3dVector] = {
    val aside = Pga3dVector.crossRightHanded(towards, up).normalizedByNorm
    val above = Pga3dVector.crossRightHanded(aside, towards)
    Array.tabulate(256) { i =>
      val (r, a) = (0.00465 * Math.sqrt((i + 0.5) / 256), i * 2.39996323)
      towards + aside * (r * Math.cos(a)) + above * (r * Math.sin(a))
    }
  }

  private def truth(patch: Patch, shift: Pga3dVector): Array[Double] = {
    val boxes = patch.casters.toArray
    IntStream.range(0, columns * rows).parallel().mapToDouble { i =>
      val p = patch.place(i) - shift
      var lit = 0
      for (way <- directions) {
        var k = 0
        var isLit = true
        while (isLit && k < boxes.length) {
          val b = boxes(k)
          val (x0, x1) = ((b.min.x - p.x) / way.x, (b.max.x - p.x) / way.x)
          val (y0, y1) = ((b.min.y - p.y) / way.y, (b.max.y - p.y) / way.y)
          val (z0, z1) = ((b.min.z - p.z) / way.z, (b.max.z - p.z) / way.z)
          val enter = Math.max(Math.max(Math.min(x0, x1), Math.min(y0, y1)), Math.min(z0, z1))
          val leave = Math.min(Math.min(Math.max(x0, x1), Math.max(y0, y1)), Math.max(z0, z1))
          if (enter <= leave && leave > 0) isLit = false
          k += 1
        }
        if (isLit) lit += 1
      }
      lit / 256.0
    }.toArray
  }

  private def shiftOf(patch: Patch, frame: Int): Pga3dVector = Pga3dVector(0.0061, 0, 0.0037) * (frame * patch.step / 0.012)

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("penumbra", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    given device: VulkanDevice = scope(new VulkanDevice(instance))
    val asked = if (args.length < 2) ArraySeq.from(ShadowFilter.values.map(_.toString)) else ArraySeq.from(args.drop(1))
    val filters = asked.map { name =>
      if (!name.endsWith(".glsl")) (name, ShadowFilter.valueOf(name), LightGlsl.penumbra)
      else (Path.of(name).getFileName.toString.stripSuffix(".glsl"), ShadowFilter.Penumbra, GlslReplacement.read(LightGlsl.sunFilter.name, Path.of(name)))
    }
    for (patch <- patches) {
      val truths = ArraySeq.tabulate(frames)(t => truth(patch, shiftOf(patch, t)))
      save(args(0), s"${patch.name}-truth", truths(0))
      for ((name, filter, text) <- filters) {
        val shares = seen(new ReplacingCompiler(glsl, if (filter == ShadowFilter.Penumbra) ArraySeq(text) else ArraySeq.empty), patch, filter)
        save(args(0), s"${patch.name}-$name", shares(0))
        val error = Math.sqrt((for (t <- 0 until frames; i <- shares(t).indices) yield Math.pow(shares(t)(i) - truths(t)(i), 2)).sum / frames / truths(0).length)
        val edges = truths(0).count(share => share > 0.02 && share < 0.98)
        println(f"${patch.name}%-7s $name%-9s error $error%.4f, places of $columns x $rows that jump ${jumps(shares, truths, 0.03)}%6.0f over 3 %%, ${jumps(shares, truths, 0.1)}%5.0f over 10 %%; in penumbra $edges")
      }
    }
  }

  /** a frame, by how far one is from the middle of its neighbours, more than the truth is */
  private def jumps(shares: ArraySeq[Array[Double]], truths: ArraySeq[Array[Double]], least: Double): Double = {
    def uneven(of: ArraySeq[Array[Double]], t: Int, i: Int): Double = Math.abs(of(t)(i) - (of(t - 1)(i) + of(t + 1)(i)) / 2)
    (for (t <- 1 until frames - 1; i <- truths(0).indices) yield if (uneven(shares, t, i) - uneven(truths, t, i) > least) 1 else 0).sum.toDouble / (frames - 2)
  }

  private def seen(glsl: ShaderCompiler, patch: Patch, filter: ShadowFilter)(using VulkanDevice): ArraySeq[Array[Double]] = withScope { scope =>
    val sun = scope(new SunScene(glsl, new TestSuns(ArraySeq(TestSuns.sun(towards))), SunShadows(filter = filter), new OneVersion(0), PreciseShadows(filter = if (filter == ShadowFilter.Penumbra) ShadowFilter.Tent7 else filter)))
    given Arena = Arena.ofAuto()
    val floor = SolidMesh.box("floor", Pga3dAABB(Pga3dPoint(-60, -1, -60), Pga3dPoint(60, 0, 60)))
    sun.scene.add(sun.scene.load(Model(floor, Material("floor"))), Pga3dMotor.id)
    val nodes = patch.casters.map(caster => sun.scene.add(sun.scene.load(Model(SolidMesh.box("caster", caster), Material("caster"))), Pga3dMotor.id))
    val eye = patch.place(rows / 2 * columns + columns / 2) + (if (patch.isBoxed) Pga3dVector(0, 0.8, -0.4) else Pga3dVector(0, 1.7, -1))
    val picture = scope(new HdrPicture("penumbra", 2560, 1440))
    val viewpoint = Viewpoint(Camera(eye, Pga3dVector(0, -1, 0.6), up, Pga3dViewWindow.symmetric(0.9, 16.0 / 9)), picture)
    val places = ArraySeq.tabulate(columns * rows)(i => (patch.place(i), up))
    val cabin = Pga3dAABB(Pga3dPoint(-0.3, -0.2, -1.3), Pga3dPoint(1.1, 1.3, 0.8))

    def frame(t: Int): Array[Double] = {
      val pose = Pga3dTranslator.addVector(shiftOf(patch, t)).toMotor
      nodes.foreach(sun.scene.move(_, pose))
      if (patch.isBoxed) sun.boxes.ask(Placement.id, cabin, priority = 0)
      sun.frame(viewpoint, places).toArray
    }
    for (_ <- 0 until 30) frame(0)
    ArraySeq.tabulate(frames)(frame)
  }

  private def save(folder: String, name: String, shares: Array[Double]): Unit = {
    new File(folder).mkdirs()
    val image = new BufferedImage(columns, rows, BufferedImage.TYPE_INT_RGB)
    for (i <- shares.indices) {
      val grey = Math.round(255 * Math.pow(0.12 + 0.88 * shares(i), 1 / 2.2)).toInt
      image.setRGB(i % columns, i / columns, grey * 0x10101)
    }
    ImageIO.write(image, "png", new File(folder, s"$name.png"))
  }
}
