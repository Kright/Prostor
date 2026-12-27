package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.{Material, MaterialState, Model}
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.util.Using

/** What a layer of markings costs; then how much of the markings on a [[MarkedGround]] is seen, by the ways of `scene/DESIGN.md`, on three displays of
 * 2560×1440 while the eye goes on. The first argument is a part of the name of a device, `cost` leaves the second part out. */
object MarkingBenchmark {
  private val frames = 8
  /** metres */
  private val step = 0.4

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("markings", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    for (card <- instance.devices if card.name.contains(args(0))) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, VulkanNeeds(), card))
      println(s"$device")
      cost(glsl)
      if (!args.contains("cost")) quality(glsl)
    }
  }

  private def quality(glsl: ShaderCompiler)(using VulkanDevice): Unit = {
    val ways = Seq(
      ("Marking", MaterialState.Marking(), 0.0),
      ("Blended", MaterialState.Blended, 0.0),
      ("Opaque", MaterialState.Opaque, 0.0)) ++
      Seq(0.001, 0.01, 0.05).map(shift => (s"Blended, $shift of the way nearer", MaterialState.Blended, shift))
    println(s"metres from the eye: ${MarkingMeasure.rings.mkString(", ")}; percent")
    for (metresAbove <- Seq(0.01, 0.0); samples <- Seq(4, 1)) Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      val ground = new MarkedGround(metresAbove)
      val bare = shown(glsl, ground, isGround = true, state = null, shift = 0, samples)
      val alone = shown(glsl, ground, isGround = false, MaterialState.Marking(), shift = 0, samples)
      for ((way, state, shift) <- ways) {
        val measure = new MarkingMeasure
        for ((seen, i) <- shown(glsl, ground, isGround = true, state, shift, samples).zipWithIndex) measure.add(bare(i), alone(i), seen)
        println(f"$metresAbove%.2f m above, $samples samples, $way%-32s $measure")
      }
    }
  }

  /** by the pass of colour, of layers that cover the picture */
  private def cost(glsl: ShaderCompiler)(using device: VulkanDevice): Unit = Using.resource(Arena.ofShared()) { arena =>
    given Arena = arena
    withScope { scope =>
      val noon = DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(60_000, 56_000, 50_000))
      val environment = new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), noon)
      val picture = scope(new HdrPicture("cost", 1280, 800))
      val scene = scope(new Scene(glsl, environment, picture.colorOverDepth.targets, new LodByError(pixels = 1)))
      val ground = MeshShapes.terrain(cells = 40, minX = -500, minZ = -500, side = 1000, (_, _) => 0.0)
      scene.add(scene.load(Model(ground, Material("ground"))), Pga3dMotor.id)
      val layers = Seq.tabulate(4)(i => scene.add(scene.load(Model(ground, Material(s"layer $i", MaterialState.Marking(i), opacity = 0.5))), Pga3dMotor.id))
      // straight down
      val pose = Pga3dTranslator.addVector(Pga3dVector(0, 20, 0)).geometric(Pga3dRotor(Math.sqrt(0.5), xy = 0, xz = 0, yz = -Math.sqrt(0.5)))
      val viewpoint = TestStreet.oneDisplay(pose, 1280, 800)
      for (count <- 0 to layers.size) {
        for ((layer, i) <- layers.zipWithIndex) scene.show(layer, i < count)
        val times = Seq.fill(400) {
          val list = device.queue.begin("cost")
          val draws = scene.prepass(list, scene.select(list, viewpoint), picture)
          scene.opaque(list, draws)
          list.end()
          device.queue.submit(list).await()
          val record = list.record
          (0 until record.rowCount).filter(record.labelOf(_).endsWith("color_over_depth")).map(record.gpuNsOf).sum / 1e3
        }
        println(f"$count layers over 1280×800, MSAA 4: ${times.drop(200).sorted.apply(100)}%.0f µs of colour")
      }
    }
  }

  /** @param state of the markings, null for none */
  private def shown(glsl: ShaderCompiler, ground: MarkedGround, isGround: Boolean, state: MaterialState | Null, shift: Double, samples: Int)
                   (using VulkanDevice, Arena): Seq[HdrTestPixels] = withScope { scope =>
    val picture = scope(new HdrPicture("markings", 3 * 2560, 1440, samples = samples))
    val scene = scope(new Scene(glsl, MarkedGround.dark, picture.colorOverDepth.targets, new LodByError(pixels = 1), MarkedGround.types))
    if (isGround) scene.add(scene.load(ground.ground), Pga3dMotor.id)
    if (state != null) scene.add(scene.load(ground.markings(state, shift)), Pga3dMotor.id)
    scene.add(scene.load(MarkedGround.box), FlatArray.from(ground.things))
    Seq.tabulate(frames) { i =>
      val viewpoint = TestCameras.cockpit(MarkedGround.driver(step * i), 2560, 1440)
      summon[VulkanDevice].queue.run("markings") { list =>
        val draws = scene.prepass(list, scene.select(list, viewpoint), picture)
        scene.opaque(list, draws)
        scene.blended(list, draws)
        picture.resolve(list)
      }
      HdrTestPixels.of(picture)
    }
  }
}
