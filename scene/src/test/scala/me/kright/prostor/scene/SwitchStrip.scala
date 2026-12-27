package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.Model
import me.kright.prostor.tone.PlainTone
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A tree and a rock on their way through the band, a picture for each quarter, with four samples and with one: at the distance at which an
 * error of a pixel makes them switch. The first argument is a part of the name of a device, the second a folder. */
object SwitchStrip {
  private val (width, height, fovY) = (128, 128, 0.14)

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("strip", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    for (card <- instance.devices if card.name.contains(args(0))) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, VulkanNeeds(), card))
      Using.resource(Arena.ofShared()) { arena =>
        given Arena = arena
        for ((name, model, middle, from) <- ArraySeq(("tree", SwitchShapes.tree(), 5.0, 1), ("rock", SwitchShapes.rock(), 0.0, 3)); samples <- ArraySeq(4, 1)) {
          draw(glsl, model, middle, from, samples, Path.of(args(1)).resolve(s"$name-$samples"))
        }
      }
    }
  }

  private def draw(glsl: ShaderCompiler, model: Model, middle: Double, from: Int, samples: Int, folder: Path)(using device: VulkanDevice): Unit = withScope { scope =>
    val sun = DirectionalLight(Pga3dVector(0.4, 0.8, -0.45).normalizedByNorm, Illuminance(60_000, 56_000, 50_000))
    val picture = scope(new HdrPicture("strip", width, height, samples = samples))
    picture.exposure = Exposure.ofEv100(14)
    val shown = scope(new VulkanImage(VulkanImageInfo("strip/shown", VulkanFormat.Rgba8, width, height, target = true)))
    val tone = scope(new PlainTone(glsl))
    val mesh = (model.root.children.flatMap(_.parts) ++ model.root.parts).head.mesh
    val distance = mesh.lods(from + 1).error * height / fovY
    println(f"$folder: from the version $from of ${mesh.lods(from).indexCount / 3} triangles to one of ${mesh.lods(from + 1).indexCount / 3}, $distance%.0f m away")
    for (quarter <- 0 to 4) withScope { ofQuarter =>
      val environment = new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), sun)
      val scene = ofQuarter(new Scene(glsl, environment, HdrPicture.formats(samples), new OneVersion(from + quarter / 4.0)))
      scene.add(scene.load(model), TestScenes.at(0, 0, distance))
      val eye = Pga3dPoint(0, middle, 0)
      val viewpoint = Viewpoint(eye, ArraySeq(ViewGroup(Camera(TestScenes.at(0, middle, 0).pose, fovY, aspect = 1), 0, 0, width, height)))
      device.queue.run("strip") { list =>
        val draws = scene.prepass(list, scene.select(list, viewpoint), picture)
        scene.opaque(list, draws)
        picture.resolve(list)
        tone.draw(list, picture, shown)
      }
      VulkanPng.save(shown.whole, folder.resolve(s"$quarter.png"))
    }
  }
}
