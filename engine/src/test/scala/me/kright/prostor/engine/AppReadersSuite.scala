package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.importer.{ImportSettings, ModelReader, TestBoxes, TestFolders}
import me.kright.prostor.loading.{ModelReaders, PartFile, WholeWithin, WorldPart}
import me.kright.prostor.model.{LinearColor, ModelException, Placement}
import me.kright.prostor.scene.{SceneLimits, SceneModel}
import me.kright.prostor.scenefile.Layout
import me.kright.prostor.vulkan.*
import org.scalatest.BeforeAndAfterEach

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** files in a format of the program, everywhere where those of glTF are read */
class AppReadersSuite extends ProstorAppTests with BeforeAndAfterEach {
  private var folder = Path.of("")

  override def beforeEach(): Unit = folder = Files.createTempDirectory("prostor-app-readers")

  override def afterEach(): Unit = TestFolders.delete(folder)

  private def withApp[T](card: VulkanPhysicalDevice, readers: ModelReader*)(body: ProstorApp => T): T =
    Using.resource(new ProstorApp("test", 64, 64, new HeadlessRun(100), validation = VulkanValidation.Core, card = sameAs(card), cache = folder.resolve("cache"),
      readers = ArraySeq.from(readers), sceneLimits = _ => SceneLimits(geometryBytes = 8 << 20, imageBytes = 8 << 20, objects = 4096, materials = 256)))(body)

  private def colorOf(model: SceneModel | Null): LinearColor = model.nn.material("paint").value.baseColor

  private def boxCount(model: SceneModel | Null): Int = model.nn.model.root.parts.size

  cardTest("it is opened by its path; a second start does not call the reader, and a file beside it that is edited, or another version of the reader, does") { card =>
    val file = TestBoxes.write(folder.resolve("yard/crate.BOXES"))
    for ((color, version, reads) <- Vector(("0.8 0.1 0.05", 1, 1), ("0.8 0.1 0.05", 1, 0), ("0.1 0.8 0.05", 1, 1), ("0.1 0.8 0.05", 1, 0), ("0.1 0.8 0.05", 2, 1), ("0.1 0.8 0.05", 2, 0))) {
      if (Files.readString(TestBoxes.colorOf(file)) != color) Files.writeString(TestBoxes.colorOf(file), color)
      val boxes = new TestBoxes(version)
      withApp(card, boxes.reader) { app =>
        val crate = app.load(file)
        emptyTurn(app)
        assert(crate.isLoaded && crate.name == "crate.BOXES" && crate.notes.isEmpty && boxCount(crate.model) == 2)
        assert(colorOf(crate.model) == LinearColor(color.split(' ')(0).toDouble, color.split(' ')(1).toDouble, 0.05))
        assert(Math.abs(crate.model.nn.model.box.size.x - 1.1 * version) < 1e-6 && boxes.reads.get == reads, s"$color, version $version")
      }
    }
  }

  cardTest("it stands in a layout beside glTF, and is read again there when the file beside it changes") { card =>
    TestBoxes.write(folder.resolve("props/crate.boxes"))
    TestCarFile.write(folder.resolve("props/car.gltf"))
    val layout = Layout.parse(
      """{"layout":1}
        |{"model":"crate","file":"props/crate.boxes"}
        |{"model":"car","file":"props/car.gltf"}
        |{"thing":"crate-1","model":"crate","at":[0,0,8]}
        |{"thing":"car-1","model":"car","at":[3,0,8]}
        |""".stripMargin, folder)
    withApp(card, new TestBoxes().reader) { app =>
      val yard = app.stand(layout)
      emptyTurn(app)
      assert(colorOf(yard.model("crate")) == LinearColor(0.8, 0.1, 0.05) && yard.model("car") != null)
      Files.writeString(TestBoxes.colorOf(folder.resolve("props/crate.boxes")), "0.05 0.1 0.8")
      yard.readChanged()
      emptyTurn(app)
      assert(colorOf(yard.model("crate")) == LinearColor(0.05, 0.1, 0.8))
    }
  }

  cardTest("a world streams it, and finds the parts by its path") { card =>
    val file = TestBoxes.write(folder.resolve("tile.boxes"))
    val boxes = new TestBoxes
    for (_ <- 0 until 2) withApp(card, boxes.reader) { app =>
      app.world.rule = new WholeWithin(100)
      val part = app.world.add(WorldPart("tile", Pga3dAABB(Pga3dPoint(-1, -1, 7), Pga3dPoint(1, 1, 9)), PartFile(file, Placement.at(0, 0, 8))))
      app.nextFrame()
      app.world.follow(app.look(Pga3dMotor.id))
      app.draw(app.look(Pga3dMotor.id))
      assert(part.isThere && part.failure == null && part.nodesOf(file).size == 1 && part.nodesOf(folder.resolve("other.boxes")).isEmpty)
    }
    assert(boxes.reads.get == 1)
  }

  cardTest("a tool that has the same readers prepares it for the program") { card =>
    val file = TestBoxes.write(folder.resolve("crate.boxes"))
    val (ofTool, ofProgram) = (new TestBoxes, new TestBoxes)
    withApp(card, ofProgram.reader) { app =>
      app.modelCache.nn.prepare(new ModelReaders(ofTool.reader).source(file), _.run(), ImportSettings(compress = app.device.has(VulkanFeature.TextureCompressionBc)))
      val crate = app.load(file)
      emptyTurn(app)
      assert(crate.isLoaded && ofTool.reads.get == 1 && ofProgram.reads.get == 0)
    }
  }

  cardTest("what is wrong in it is told with the file and the place; an ending that nobody reads, with those there are; and all else goes on") { card =>
    val spoilt = TestBoxes.write(folder.resolve("spoilt.boxes"), boxes = "crate 1 0.6 1\nlid 1")
    withApp(card, new TestBoxes().reader) { app =>
      def failureOf(file: Path): String = {
        val loaded = app.load(file).onFailure(_ => ())
        emptyTurn(app)
        val why = loaded.failure
        loaded.close()
        if (why == null) "" else why.getMessage.nn
      }

      assert(failureOf(spoilt) == s"$spoilt: line 2: 'lid 1' is no box")
      val unknown = folder.resolve("car.fbx")
      assert(failureOf(unknown).startsWith(unknown.toString) && failureOf(unknown).contains(".boxes, .glb, .gltf"))
      app.load(unknown)
      assert(intercept[ModelException](app.nextFrame()).getMessage.nn.contains(".boxes, .glb, .gltf"))
    }
  }

  cardTest("a reader of the program in the place of glTF is called for that ending") { card =>
    val file = TestBoxes.write(folder.resolve("crate.glb"))
    val boxes = new TestBoxes(ending = ".glb")
    withApp(card, boxes.reader) { app =>
      val crate = app.load(file)
      emptyTurn(app)
      assert(boxes.reads.get == 1 && boxCount(crate.model) == 2)
    }
  }
}
