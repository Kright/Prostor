package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{HdrPicture, Radiance, TestCameras}
import me.kright.prostor.model.*
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

/** What `Scene.change` takes the loop when all of a large model gets other levels among 100 000 other objects, on the devices whose names have the first argument. */
object SceneLevelsBenchmark {
  private val rounds = 200
  private val (meshCount, materialCount, nodeCount) = (300, 100, 1000)

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("levels", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    for (card <- instance.devices if card.name.contains(args.headOption.getOrElse(""))) {
      given device: VulkanDevice = scope(new VulkanDevice(instance, VulkanNeeds(), card))
      for (isShared <- ArraySeq(false, true)) withScope(measure(glsl, isShared, _))
    }
  }

  /** @param isShared whether another model has its meshes too */
  private def measure(glsl: ShaderCompiler, isShared: Boolean, scope: CloseableScope)(using device: VulkanDevice): Unit = {
    given Arena = Arena.ofAuto()

    val random = new Random(1)
    val scene = scope(new Scene(glsl, new Moonless(Radiance(1, 1, 1)), HdrPicture.formats(), new LodByError(pixels = 1)))
    scope(scene.trackCasters())
    def place(): Placement = {
      val at = TestCameras.vector(random, 500)
      TestScenes.at(at.x, at.y, at.z)
    }

    val other = scene.load(Model(TestParts.mesh(random, "other"), Material("other")))
    for (_ <- 0 until 100_000) scene.add(other, place())

    val ball = LeveledShapes.ball()
    def meshesFrom(first: Int): ArraySeq[Mesh] = {
      val mesh = LeveledShapes.from(first, ball)
      ArraySeq.fill(meshCount)(new Mesh(mesh.name, mesh.positions, mesh.surface, mesh.hasTangents, mesh.colors, mesh.indices, mesh.lods, mesh.missing))
    }
    val images = ArraySeq.tabulate(materialCount) { i =>
      val image = TestParts.image(random, s"image $i", 64, 64, levels = 7)
      new TexelImage(image.name, 64, 64, image.format, image.srgb, image.levels, content = image.name)
    }
    val meshes = meshesFrom(3)
    val materials = images.map(image => Material(image.name, baseColorMap = TestParts.texture(LeveledShapes.from(3, image))))
    val nodes = ArraySeq.tabulate(nodeCount)(i => Node(s"$i", place(), ArraySeq(MeshPart(meshes(i % meshCount), materials(i % materialCount))), ArraySeq.empty))
    val model = scene.load(new Model(Node("large", Placement.id, ArraySeq.empty, nodes), ArraySeq.empty))
    scene.add(model, Placement.id)
    if (isShared) meshes.foreach(mesh => scene.load(Model(mesh, Material("shared"))))

    val viewpoint = TestScenes.cockpit(random, Pga3dPoint(0, 0, 0), displays = 1)
    def frame(): Unit = device.queue.run("bench")(scene.select(_, viewpoint)).await()
    frame()
    val finer = ArraySeq(0, 3).map(first => (first, meshesFrom(first)))
    val (changes, frames) = (ArrayBuffer[Double](), ArrayBuffer[Double]())
    for (round <- 0 until rounds) {
      val (first, streams) = finer(round % 2)
      val levels = scene.loadLevels(model, meshes.zip(streams).map((of, now) => (of = of, now = now)), images.map(LeveledShapes.from(first, _)))
      val begun = System.nanoTime()
      scene.change(levels)
      val changed = System.nanoTime()
      frame()
      changes += (changed - begun) / 1e6
      frames += (System.nanoTime() - changed) / 1e6
      for (_ <- 0 until 3) frame()
    }
    def told(ms: ArrayBuffer[Double]): String = f"first ${ms(0)}%.2f, median ${ms.takeRight(rounds / 2).sorted.apply(rounds / 4)}%.2f, longest of the last half ${ms.takeRight(rounds / 2).max}%.2f"
    println(s"$device, $meshCount meshes, $materialCount materials and images, $nodeCount nodes, shared $isShared, ms: change ${told(changes)}; the frame after it ${told(frames)}")
  }
}
