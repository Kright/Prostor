package me.kright.prostor.light

import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.{LinearColor, Material, Model, Placement, SolidMesh}
import me.kright.prostor.tone.{EyeTone, Glare}
import me.kright.prostor.scene.{LodByError, Scene, TestShapes}
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.{Arena, ValueLayout}
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** A drive along a road by night with glare on, with lenses alone and with far lamps as points: a video of each and how much blinks. The first
 * argument is a part of the name of a device, the second a folder. */
object NightRoad {
  private val (width, height, frames) = (960, 600, 240)

  def main(args: Array[String]): Unit = withScope { scope =>
    val folder = Path.of(args(1))
    Files.createDirectories(folder)
    val instance = scope(new VulkanInstance("night road", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    given device: VulkanDevice = scope(new VulkanDevice(instance, on = instance.devices.find(_.name.contains(args(0))).get))
    for ((speed, metres) <- ArraySeq("slow" -> 0.1, "fast" -> 0.5); samples <- ArraySeq(4, 1); lampPixels <- ArraySeq(0.0, 4.0)) {
      val name = s"$speed-$samples-samples-${if (lampPixels == 0) "lenses" else "points"}"
      println(s"$name: ${drive(glsl, folder.resolve(s"$name.mkv"), samples, lampPixels, metres)}")
    }
  }

  private def drive(glsl: ShaderCompiler, file: Path, samples: Int, lampPixels: Double, step: Double)
                   (using device: VulkanDevice): String = Using.resource(Arena.ofShared()) { arena =>
    given Arena = arena
    withScope { scope =>
      val moon = DirectionalLight(Pga3dVector(0.3, 0.8, -0.5).normalizedByNorm, Illuminance(0.2, 0.2, 0.25))
      val environment = new PlainEnvironment(Radiance(0.003, 0.004, 0.008), Radiance(0.002, 0.002, 0.002), moon)
      val scene = scope(new Scene(glsl, environment, HdrPicture.formats(samples), new LodByError(pixels = 1), lighting = LampLighting))
      val lamps = road(scene)
      val lenses = lamps.zipWithIndex.map((lamp, i) => scene.lens(lamp.node, lamp = i))
      val light = new FrameLamps
      val picture = scope(new HdrPicture("road", width, height, samples = samples))
      picture.exposure = Exposure.ofEv100(6)
      val shown = scope(new VulkanImage(VulkanImageInfo("road/shown", VulkanFormat.Rgba8, width, height, target = true)))
      val glare = scope(new Glare(glsl))
      val tone = scope(new EyeTone(glsl, glare))
      val pictures = scope(new BeamPictures)
      val farLamps = scope(new FarLamps(glsl, environment))
      val readback = scope(new VulkanReadback("road/pixels", shown.whole.bytes))
      val blinks = new BlinkMeter(width, height)

      Using.resource(new VideoFile(file, width, height, VideoFile.lossless*)) { video =>
        for (frame <- 0 until frames) {
          val eye = Pga3dPoint(0.002 * frame, 1.5, step * frame)
          val camera = Camera(eye, Pga3dVector(0.02 + 0.00012 * frame, 0.03, 1), Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(0.35, width.toDouble / height))
          val viewpoint = Viewpoint(camera, picture)
          for (lamp <- lamps if lamp.speed != 0) scene.move(lamp.node, lamp.place(frame))
          device.queue.run("road") { list =>
            light.write(list, viewpoint, lamps.size, lampPixels)(i => LampRow.of(lamps(i).lamp, pictures(lamps(i).lamp.beam), lamps(i).node.inWorld(), lenses(i)))
            val seen = scene.select(list, viewpoint)
            scene.opaque(list, scene.prepass(list, seen, picture), light)
            farLamps.draw(list, viewpoint, picture, light)
            picture.resolve(list)
            tone.prepare(list, viewpoint, picture)
            tone.draw(list, picture, shown)
            list.read(shown.whole, readback)
          }
          val pixels = readback.await().toArray(ValueLayout.JAVA_BYTE)
          blinks.add(pixels)
          video.add(pixels)
        }
      }
      blinks.toString
    }
  }

  /** of all lamps here: bright ahead, a little of it aside */
  private def shape(angle: Double): Double = 0.02 + 0.98 * Math.pow(Math.max(Math.cos(angle), 0), 4)

  private def beam(candela: Double): Beam = Beam.around(direction => candela * shape(Math.acos(Math.clamp(direction.z, -1.0, 1.0))))

  /** 80 posts on both sides, 16 headlamps that come and 12 tail lights that go, with twigs before the posts of the right side */
  private def road(scene: Scene)(using Arena, VulkanDevice): ArraySeq[RoadLamp] = {
    val asphalt = Material("asphalt", baseColor = LinearColor(0.08, 0.08, 0.08), roughness = 0.9)
    def box(x0: Double, y0: Double, z0: Double, x1: Double, y1: Double, z1: Double): Unit = {
      scene.add(scene.load(Model(SolidMesh.box("box", Pga3dAABB(Pga3dPoint(x0, y0, z0), Pga3dPoint(x1, y1, z1))), asphalt)), Pga3dMotor.id)
    }

    val lamps = ArrayBuffer[RoadLamp]()
    def lamp(x: Double, y: Double, z: Double, lens: Double, beam: Beam, color: LampColor, facing: Pga3dVector, speed: Double = 0): Unit = {
      val glass = Material("lens", baseColor = LinearColor.black, emission = LinearColor(color.r, color.g, color.b))
      val place = Placement(Pga3dTranslator.addVector(Pga3dVector(x, y, z)).geometric(TestNight.facing(facing)), scale = lens / 2)
      lamps += new RoadLamp(Lamp(beam, color), place, scene.add(scene.load(Model(TestShapes.sphere(rings = 8), glass)), place), speed)
    }

    box(-300, -1, -20, 300, 0, 3000)
    box(-300, 0, 2990, 300, 12, 2999)
    val sodium = LampColor.ofKelvin(2200)
    val street = beam(3000)
    for (i <- 0 until 40; side <- Seq(-1, 1)) {
      val z = 60 + 35.0 * i
      box(side * 9 - 0.07, 0, z - 0.07, side * 9 + 0.07, 8, z + 0.07)
      box(side * 9 - 0.2, 8.02, z - 0.3, side * 9 + 0.2, 8.1, z + 0.3)
      lamp(side * 9, 7.85, z, lens = 0.24, street, sodium, facing = Pga3dVector(0, -1, 0))
    }
    val (head, tail) = (beam(1000), beam(20))
    for (i <- 0 until 8; side <- Seq(-1, 1)) lamp(-3 + side * 0.7, 0.7, 150 + 130 * i, lens = 0.16, head, LampColor.white, facing = Pga3dVector(0, 0, -1), speed = -0.3)
    for (i <- 0 until 6; side <- Seq(-1, 1)) lamp(3 + side * 0.7, 0.8, 90 + 110 * i, lens = 0.14, tail, LampColor.like(1, 0.05, 0.015), facing = Pga3dVector(0, 0, -1), speed = 0.2)
    for (i <- 0 until 26) box(1.0 + 0.1 * i, 0.5, 129.995, 1.008 + 0.1 * i, 9, 130.005)
    lamps.to(ArraySeq)
  }
}
