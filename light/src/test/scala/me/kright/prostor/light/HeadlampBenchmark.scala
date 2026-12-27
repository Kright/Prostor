package me.kright.prostor.light

import me.kright.gametools.pga3d.*
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.view.{Camera, ViewGroup, Viewpoint}
import me.kright.prostor.light.shadow.LampMap
import me.kright.prostor.model.*
import me.kright.prostor.scene.OneVersion
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.awt.image.BufferedImage
import java.io.File
import java.lang.foreign.Arena
import java.util.stream.IntStream
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq

/** Shadows of posts and of a kerb in the light of a headlamp of a car that drives and leans, seen from it, by the map of a cone and of a window: how far they are
 * from exact ones and how many pixels jump, more than exact ones do. The first argument is a folder for pictures. */
object HeadlampBenchmark {
  private val (columns, rows, frames) = (400, 240, 40)
  private val up = Pga3dVector(0, 1, 0)
  private val lamp = Pga3dPoint(0.6, 0.65, 0)

  private def box(x: Double, y: Double, z: Double, w: Double, h: Double, d: Double): Pga3dAABB = Pga3dAABB(Pga3dPoint(x, y, z), Pga3dPoint(x + w, y + h, z + d))

  private val casters: ArraySeq[Pga3dAABB] =
    ArraySeq.tabulate(12)(i => box(if (i % 2 == 0) 1.6 else -1.9, 0, 9 + 6 * i, 0.08, 1.1, 0.08)) ++
      ArraySeq.tabulate(8)(i => box(-0.75, 0, 12 + 9 * i, 0.3, 0.14, 1.5)) :+ box(3, 0, 0, 0.3, 0.14, 120)

  /** of the car in a frame: 15 m/s, and it leans by a degree and a half and nods by a half of one */
  private def pose(frame: Int, leans: Boolean): Pga3dMotor = {
    val (lean, nod) = if (leans) (0.026 * Math.sin(0.13 * frame), 0.008 * Math.sin(0.19 * frame + 1)) else (0.0, 0.0)
    Pga3dTranslator.addVector(Pga3dVector(0, 0, 0.25 * frame)).geometric(Pga3dRotor.rotation(up, Pga3dVector(lean, 1, nod).normalizedByNorm))
  }

  /** where a pixel meets the road, seen by a driver who does not lean */
  private def onRoad(frame: Int, column: Double, row: Double): Pga3dPoint = {
    val (x, y) = (0.36 * (1 - 2 * column / columns), -0.012 - 0.2 * row / rows)
    Pga3dPoint(x / -y * 1.25, 0, 0.25 * frame + 1.25 / -y)
  }

  private def truth(frame: Int, leans: Boolean): Array[Double] = {
    val from = pose(frame, leans).sandwich(lamp).toPoint
    val boxes = casters.toArray
    IntStream.range(0, columns * rows).parallel().mapToDouble { i =>
      var lit = 0
      for (k <- 0 until 16) {
        val way = onRoad(frame, i % columns + (k % 4 + 0.5) / 4, i / columns + (k / 4 + 0.5) / 4) - from
        if (!boxes.exists(isBetween(from, way, _))) lit += 1
      }
      lit / 16.0
    }.toArray
  }

  /** all beams light it */
  private def isLit(frame: Int, leans: Boolean, i: Int): Boolean = {
    val car = pose(frame, leans)
    val way = onRoad(frame, i % columns + 0.5, i / columns + 0.5) - car.sandwich(lamp).toPoint
    val ahead = way.antiDotI(car.axisZ)
    Math.abs(way.antiDotI(car.axisX) / ahead) < 0.34 && way.antiDotI(car.axisY) / ahead > -0.145
  }

  private def isBetween(from: Pga3dPoint, way: Pga3dVector, b: Pga3dAABB): Boolean = {
    val (x0, x1) = ((b.min.x - from.x) / way.x, (b.max.x - from.x) / way.x)
    val (y0, y1) = ((b.min.y - from.y) / way.y, (b.max.y - from.y) / way.y)
    val (z0, z1) = ((b.min.z - from.z) / way.z, (b.max.z - from.z) / way.z)
    val enter = Math.max(Math.max(Math.min(x0, x1), Math.min(y0, y1)), Math.min(z0, z1))
    val leave = Math.min(Math.min(Math.max(x0, x1), Math.max(y0, y1)), Math.max(z0, z1))
    enter <= leave && leave > 0 && enter < 1 - 1e-6
  }

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("headlamp", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    given device: VulkanDevice = scope(new VulkanDevice(instance))
    val whole = Beam.picture(_ => 100, width = 1.4, height = 0.68)
    val low = Beam.window(_ => 100, left = 0.7, right = 0.7, bottom = 0.34, top = 0.09)
    val narrow = Beam.window(_ => 100, left = 0.35, right = 0.35, bottom = 0.155, top = 0.02)
    val beams = ArraySeq(
      ("cone, level", Beam.cone(100, 0.1, whole.outer), true), ("80 x 39, level", whole, true), ("80 x 39", whole, false),
      ("80 x 25, level", low, true), ("80 x 25", low, false), ("cone of 40 x 10, level", Beam.cone(100, 0.1, narrow.outer), true), ("40 x 10", narrow, false))
    for (leans <- ArraySeq(false, true)) {
      val truths = ArraySeq.tabulate(frames)(truth(_, leans))
      save(args(0), s"truth-$leans", truths(0))
      for (share <- ArraySeq(1.0, 2.0); (name, beam, isLevel) <- beams) {
        val (all, map) = seen(glsl, beam, leans, isLevel, share)
        // where not all of them shine they are taken as exact
        val shares = ArraySeq.tabulate(frames)(t => Array.tabulate(columns * rows)(i => if (isLit(t, leans, i)) all(t)(i) else truths(t)(i)))
        save(args(0), s"$name-$leans-$share", shares(0))
        val error = Math.sqrt((for (t <- 0 until frames; i <- shares(t).indices) yield Math.pow(shares(t)(i) - truths(t)(i), 2)).sum / frames / truths(0).length)
        // of a texel: across, and in height, at 10, 25 and 50 m
        def mm(per: Double): String = Seq(10, 25, 50).map(metres => f"${1000 * metres / per}%5.1f").mkString(" ")
        println(f"${if (leans) "leans" else "even "} $name%-23s map ${map.side}%4d: mm across ${mm(map.perX)}, in height ${mm(map.perY)}; error $error%.4f; jump by 3 %% ${jumps(shares, truths, 0.03)}%5.0f, by 12 %% ${jumps(shares, truths, 0.12)}%5.0f")
      }
    }
  }

  private def jumps(shares: ArraySeq[Array[Double]], truths: ArraySeq[Array[Double]], least: Double): Double = {
    def uneven(of: ArraySeq[Array[Double]], t: Int, i: Int): Double = Math.abs(of(t)(i) - (of(t - 1)(i) + of(t + 1)(i)) / 2)
    (for (t <- 1 until frames - 1; i <- truths(0).indices) yield if (uneven(shares, t, i) - uneven(truths, t, i) > least) 1 else 0).sum.toDouble / (frames - 2)
  }

  private def seen(glsl: ShaderCompiler, beam: Beam, leans: Boolean, isLevel: Boolean, share: Double)(using VulkanDevice): (ArraySeq[Array[Double]], LampMap) = withScope { scope =>
    given Arena = Arena.ofAuto()
    val scene = scope(new LampScene(glsl, LampShadows(texelsAFrame = Int.MaxValue), new OneVersion(0)))
    scene.maps.mapScale(0, share)
    for (caster <- casters :+ box(-60, -1, -20, 120, 1, 300)) scene.scene.add(scene.scene.load(Model(SolidMesh.box("box", caster), Material("box"))), Pga3dMotor.id)

    def frame(t: Int): Array[Double] = {
      val car = pose(t, leans)
      val at = car.sandwich(lamp).toPoint
      val turn = if (isLevel) TestNight.facing(car.axisZ) else car.toRotorUnsafe
      scene.light.moving.put(0, Lamp(beam, LampColor.white, reach = 120), Pga3dTranslator.addVector(at.toVectorUnsafe).geometric(turn))
      val eye = Pga3dPoint(0, 1.25, 0.25 * t)
      val viewpoint = Viewpoint(eye, ArraySeq(ViewGroup(Camera(Pga3dTranslator.addVector(eye.toVectorUnsafe).toMotor, 0.5, columns.toDouble / rows), x = 0, y = 0, columns, rows)))
      scene.frame(viewpoint, ArraySeq.tabulate(columns * rows)(i => ProbedPlace(onRoad(t, i % columns + 0.5, i / columns + 0.5), up, 0))).toArray
    }
    for (_ <- 0 until 20) frame(0)
    (ArraySeq.tabulate(frames)(frame), scene.maps.lamps(0).shown)
  }

  private def save(folder: String, name: String, shares: Array[Double]): Unit = {
    new File(folder).mkdirs()
    val image = new BufferedImage(columns, rows, BufferedImage.TYPE_INT_RGB)
    for (i <- shares.indices) image.setRGB(i % columns, i / columns, Math.round(255 * Math.pow(0.05 + 0.95 * shares(i), 1 / 2.2)).toInt * 0x10101)
    ImageIO.write(image, "png", new File(folder, s"$name.png"))
  }
}
