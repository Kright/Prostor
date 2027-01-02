package me.kright.prostor.nature

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.{AppSettings, HeadlessRun, ProstorApp}
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.SceneNode
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}

import java.nio.file.Path
import scala.util.Using

/** Where the scene changes one version of a plant for the next, both are drawn from the same place. `PROSTOR_SAVE_SWITCHES` names a folder for the pictures. */
class PlantSwitchSuite extends NatureTests {
  private inline val side = 1000
  private inline val fovY = 0.5
  private val sunny = DirectionalLight(Pga3dVector(0.6, 0.6, -0.5).normalizedByNorm, Illuminance(80_000, 80_000, 75_000))
  private val dark = DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0))
  private val folder = Option(System.getenv("PROSTOR_SAVE_SWITCHES")).map(Path.of(_))

  private def greens(pixels: HdrTestPixels): Array[Double] = pixels.all.map((x, y) => pixels.nits(x, y).g).toArray

  private def compared(finer: Array[Double], coarser: Array[Double], empty: Array[Double]): PlantSwitch = {
    def plantIn(seen: Array[Double]): IndexedSeq[Int] = seen.indices.filter(i => Math.abs(seen(i) - empty(i)) > 1e-3 * empty(i) + 1e-6)

    val (ofFiner, ofCoarser) = (plantIn(finer), plantIn(coarser))
    val light = ofFiner.map(finer(_)).sum
    PlantSwitch(light = ofCoarser.map(coarser(_)).sum / ofCoarser.size / (light / ofFiner.size),
      covered = ofCoarser.size.toDouble / ofFiner.size,
      off = finer.indices.map(i => Math.abs(finer(i) - coarser(i))).sum / light)
  }

  /** each kind's switches, seen from two sides */
  private def switches(card: VulkanPhysicalDevice, isDay: Boolean)(check: (PlantKind, Int, PlantSwitch) => Unit): Unit = {
    val settings = AppSettings(border = 0)
    val around = if (isDay) new PlainEnvironment(Radiance(3000, 4000, 6000), Radiance(1500, 1500, 1200), sunny) else new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), dark)
    Using.resource(new ProstorApp("test", side, side, new HeadlessRun(Int.MaxValue), environment = around, types = Plants.types, startWith = _.nearest(settings),
      validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      app.exposure = Exposure.ofEv100(if (isDay) 12 else 6)
      val eye = new PlantsEye(app)
      val still = new Wind(app, x = 0, z = 0)
      val car = app.scene.add(Placement.id, "car")
      if (!isDay) app.lights.add(Lamp(Beam.cone(candela = 3e7, inner = 0.5, outer = 0.75), LampColor.white, reach = 5000), car)

      def seen(from: Pga3dPoint, to: Pga3dPoint): Array[Double] = {
        for (_ <- 0 until 3) {
          assert(app.nextFrame())
          app.scene.move(car, Placement.looking(from - Pga3dVector(0, 1, 0), to))
          val view = app.look(Placement.looking(from, to).pose, fovY)
          eye.follow(view)
          app.draw(view)
        }
        greens(light(app))
      }

      for ((kind, _) <- WoodsLook.mixed) {
        val plant = app.build(kind.name)(Plants.model(kind))
        val root: SceneNode = plant.root
        Plants.blow(app.scene, plant.model.nn, still, eye)
        val mesh = plant.model.nn.model.root.parts(0).mesh
        for (next <- 1 until mesh.lods.size; yaw <- Array(0.25, 1.6)) {
          val far = mesh.lods(next).error / (2 * Math.tan(fovY / 2) / side) + mesh.sphere.r
          val from = Pga3dPoint(Math.sin(yaw) * far, 1.65, Math.cos(yaw) * far)

          def version(number: Int): Array[Double] = {
            app.scene.fixVersion(root, number)
            val pixels = seen(from, mesh.sphere.center)
            folder.foreach(to => app.savePng(to.resolve(s"${kind.name}-$next-${if (isDay) "day" else "lamp"}-${if (number < next) "finer" else "coarser"}-${(yaw * 100).toInt}.png")))
            pixels
          }

          app.scene.show(root, isShown = true)
          val (finer, coarser) = (version(next - 1), version(next))
          app.scene.show(root, isShown = false)
          val switch = compared(finer, coarser, empty = seen(from, mesh.sphere.center))
          info(f"${kind.name} to $next from $yaw: $switch")
          check(kind, next, switch)
        }
      }
    }
  }

  private val flat = 3

  cardTest("at a switch by day both versions of a plant are nearly one picture, and its flat one is as large") { card =>
    switches(card, isDay = true) { (kind, next, switch) =>
      if (next < flat) assert(switch.off < 0.24 && Math.abs(switch.light - 1) < 0.07 && Math.abs(switch.covered - 1) < 0.04, kind.name)
      else assert(switch.light > 0.5 && switch.light < 1.1 && Math.abs(switch.covered - 1) < 0.2, kind.name)
    }
  }

  cardTest("at a switch by a lamp at the eye both versions of a plant are nearly one picture, and its flat one is as bright and as large") { card =>
    switches(card, isDay = false) { (kind, next, switch) =>
      if (next < flat) assert(switch.off < 0.24 && Math.abs(switch.light - 1) < 0.13 && Math.abs(switch.covered - 1) < 0.05, kind.name)
      else assert(switch.light > 0.85 && switch.light < 1.3 && Math.abs(switch.covered - 1) < 0.2, kind.name)
    }
  }
}


/** @param light   of a pixel of the plant in its coarser version, by that in the finer one
 *  @param covered pixels, by those of the finer one
 *  @param off     the sum of what the pixels differ by, by the light of the whole plant */
final case class PlantSwitch(light: Double, covered: Double, off: Double) {
  override def toString: String = f"light $light%.3f, covered $covered%.3f, off $off%.3f"
}
