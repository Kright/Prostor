package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.importer.{ImportSettings, MeshShapes, ModelImport}
import me.kright.prostor.model.{LinearColor, Material, MaterialState, Model, Placement}
import me.kright.prostor.tone.PlainTone
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A [[TestStreet]] as a game shows it. */
class SceneStreetSuite extends SceneSuite {
  private lazy val street = {
    if (!TestStreet.isThere) cancel(s"there are no models in ${TestStreet.folder}, run tools/models")
    new TestStreet(compress = true)
  }

  /** three displays with the car of [[TestStreet.driver]] before them */
  private def cockpit(using VulkanDevice): Viewpoint = {
    if (isSoftware) TestCameras.cockpit(TestStreet.driver(2), 640, 360) else TestCameras.cockpit(TestStreet.driver(2), 2560, 1440)
  }

  private def save(picture: HdrPicture, name: String)(using VulkanDevice): Path = withScope { scope =>
    val shown = scope(new VulkanImage(VulkanImageInfo("test/shown", VulkanFormat.Rgba8, picture.width, picture.height, target = true)))
    val tone = scope(new PlainTone(glsl))
    device.queue.run("test/tone")(tone.draw(_, picture, shown))
    val file = Path.of("target/pictures", device.toString.replaceAll("[^A-Za-z0-9]+", "-"), s"$name.png")
    VulkanPng.save(shown.whole, file)
    file.toAbsolutePath
  }

  displaysTest("a street loaded by a thread while frames go on: from one place by one display and by three") {
    if (!device.has(VulkanFeature.TextureCompressionBc)) cancel("the street is of BC7")
    val street = this.street
    withScope { scope =>
      val scene = scope(new Scene(glsl, street.environment, HdrPicture.formats(), new LodByError(pixels = 1)))
      val small = scope(new HdrPicture("test/small", 128, 80))
      val loading = new VulkanTestThread("loader")(street.models.foreach(scene.load(_).uploaded.await()))
      var framesMeanwhile = 0
      while (loading.thread.isAlive) {
        device.queue.run("test/frame")(draw(_, scene, TestStreet.oneDisplay(TestStreet.driver(0), 128, 80), small)).await()
        framesMeanwhile += 1
      }
      loading.join()
      street.fill(scene)
      info(s"$framesMeanwhile frames while it was loaded, ${scene.tables.objects.slots.taken} objects")

      val (width, height) = if (isSoftware) (640, 400) else (1280, 800)
      for ((name, viewpoint) <- ArraySeq("street" -> TestStreet.oneDisplay(TestStreet.driver(2), width, height), "street-3" -> TestCameras.cockpit(TestStreet.driver(2), width, height))) {
        withPicture(viewpoint) { picture =>
          picture.exposure = Exposure.ofEv100(14)
          device.queue.run("test/street")(draw(_, scene, viewpoint, picture))
          info(s"${save(picture, name)}")
          val seen = HdrTestPixels.of(picture)
          assert(seen.all.forall((x, y) => seen.nits(x, y).g.isFinite && seen.nits(x, y).g > 0))
        }
      }
    }
  }

  displaysTest("a patch, paint over it and tracks of tyres over both, all in the plane of the road, from the seat of a car before three displays") {
    if (!device.has(VulkanFeature.TextureCompressionBc)) cancel("the street is of BC7")
    val street = this.street
    withScope { scope =>
      val scene = scope(new Scene(glsl, street.environment, HdrPicture.formats(), new LodByError(pixels = 1)))
      street.fill(scene)
      val patch = Material("patch", MaterialState.Marking(), baseColor = LinearColor(0.045, 0.045, 0.05), roughness = 0.95)
      val paint = Material("white", MaterialState.Marking(layer = 1), baseColor = LinearColor(0.8, 0.8, 0.75), roughness = 0.6)
      val rubber = Material("rubber", MaterialState.Marking(layer = 2), baseColor = LinearColor(0.02, 0.02, 0.02), opacity = 0.7, roughness = 0.6)
      val square = MeshShapes.terrain(cells = 1, minX = -0.5, minZ = -0.5, side = 1, (_, _) => 0.0)
      val line = StreetShapes.line
      // the line is made a centimetre above the road
      val markings = ArraySeq((StreetShapes.tracks(width = 0.22), rubber, Placement.id), (line, paint, TestScenes.at(0.35, -0.01, 0)), (line, paint, TestScenes.at(-4.6, -0.01, 0)),
        (line, paint, TestScenes.at(-4.6, -0.01, 4)), (square, patch, TestScenes.at(2, 0, 27, scale = 3.5))).map((mesh, material, at) => scene.add(scene.load(Model(mesh, material)), at))

      val viewpoint = cockpit
      withPicture(viewpoint) { picture =>
        picture.exposure = Exposure.ofEv100(14)

        def shown(name: String): HdrTestPixels = {
          device.queue.run("test/street")(draw(_, scene, viewpoint, picture))
          info(s"${save(picture, name)}")
          HdrTestPixels.of(picture)
        }

        val asMarkings = shown("street-markings-3")
        for (node <- markings; material = node.parts(0).material) scene.change(material, material.value.copy(state = MaterialState.Blended))
        assert(differing(asMarkings, shown("street-markings-as-blended-3")).size > picture.width * picture.height / 1000)
      }
    }
  }

  displaysTest("lines over a street before three displays: the wire of a car, forces at its wheels, a route on the road") {
    if (!device.has(VulkanFeature.TextureCompressionBc)) cancel("the street is of BC7")
    val street = this.street
    withScope { scope =>
      val scene = scope(new Scene(glsl, street.environment, HdrPicture.formats(), new LodByError(pixels = 1)))
      val car = street.fill(scene)(0).places(0)
      val lines = scope(new Lines(glsl, hidden = 0.15))
      street.toyCar.visit { (place, node, part) =>
        if (node.name != "Fabric") part.mesh.edges(part.mesh.lods.size - 1).foreach(edge => lines.add(car(place(edge.a)), car(place(edge.b)), LineColor.green, width = 1))
      }
      for (z <- 0 until 100; x <- Seq(-1.8, 1.8)) {
        lines.add(Pga3dPoint(x, 0, 3.0 * z), Pga3dPoint(x, 0, 3.0 * z + 3), LineColor.yellow, width = 3)
        if (z % 4 == 0) lines.add(Pga3dPoint(-1.8, 0, 3.0 * z), Pga3dPoint(1.8, 0, 3.0 * z), LineColor.yellow)
      }
      for (x <- Seq(-4.2, -2.6); z <- Seq(7.0, 10.5)) {
        lines.add(Pga3dPoint(x, 0, z), Pga3dPoint(x + 0.2, 1.5, z), LineColor.red, width = 4)
        lines.add(Pga3dPoint(x, 0, z), Pga3dPoint(x, 0, z + 0.7), LineColor.blue, width = 4)
      }

      val viewpoint = cockpit
      withPicture(viewpoint) { picture =>
        picture.exposure = Exposure.ofEv100(14)
        device.queue.run("test/street") { list =>
          draw(list, scene, viewpoint, picture)
          lines.draw(list, viewpoint, picture)
          picture.resolve(list)
        }
        info(s"${save(picture, "street-lines-3")}")
      }
    }
  }

  for (file <- ArraySeq("ToyCar/ToyCar.glb", "Lantern/Lantern.glb", "FlightHelmet/FlightHelmet.gltf", "AlphaBlendModeTest/AlphaBlendModeTest.glb",
    "NegativeScaleTest/NegativeScaleTest.glb", "TextureTransformTest/TextureTransformTest.gltf", "coast_rocks_02/coast_rocks_02.gltf")) {
    deviceTest(s"$file, read, prepared and loaded by a thread while frames go on, is, bit for bit, what draws of their own make of it") {
      val path = TestStreet.folder.resolve(file)
      if (!Files.exists(path)) cancel(s"there is no $path, run tools/models")
      withScene(daylight, new OneVersion(0)) { scene =>
        withDraws(daylight) { draws =>
          Using.resource(Arena.ofShared()) { arena =>
            var model: Model | Null = null
            var loaded: SceneModel | Null = null
            val loading = new VulkanTestThread("loader")({
              val read = GltfReader.read(path)(using arena)
              val prepared = ModelImport.prepare(read, ForkJoinPool.commonPool, ImportSettings(compress = device.has(VulkanFeature.TextureCompressionBc)))(using arena)
              model = prepared
              loaded = scene.load(prepared)
            })
            val from = Pga3dPoint(3, -2, 1)
            while (loading.thread.isAlive) drawn(scene, looking(from, 64, 40))
            loading.join()

            val scale = 0.6 / TestStreet.boxOf(model.nn).halfSize.norm
            val center = TestStreet.boxOf(model.nn).center
            val at = Pga3dTranslator.addVector((from - center.toVectorUnsafe * scale).toVectorUnsafe + Pga3dVector(0.1, -0.05, 1.7)).toMotor
            scene.add(loaded.nn, Placement(at, scale))
            val viewpoint = looking(from, 640, 400)
            val seen = drawn(scene, viewpoint).save(file.takeWhile(_ != '/'))
            requireEqual(seen, plain(draws, scene, viewpoint), file)
            assert(seen.all.count((x, y) => seen.nits(x, y).r != seen.nits(x, 0).r) > 640 * 400 / 20)
          }
        }
      }
    }
  }
}
