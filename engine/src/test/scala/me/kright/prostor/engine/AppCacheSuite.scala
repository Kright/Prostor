package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.importer.{ModelCache, ModelSource, TestFolders, TestShelf, TestTable}
import me.kright.prostor.loading.{HeldExecutor, ModelReaders}
import me.kright.prostor.vulkan.*
import org.scalatest.BeforeAndAfterEach

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** models out of the cache of prepared ones, against those that are made from their glTF */
class AppCacheSuite extends ProstorAppTests with BeforeAndAfterEach {
  private var folder = Path.of("")

  override def beforeEach(): Unit = folder = Files.createTempDirectory("prostor-app-cache")

  override def afterEach(): Unit = TestFolders.delete(folder)

  private def light(card: VulkanPhysicalDevice, file: Path, cache: Path | Null): (light: Array[Byte], notes: Seq[String]) =
    Using.resource(new ProstorApp("test", 320, 200, new HeadlessRun(100), validation = VulkanValidation.Core, card = sameAs(card), cache = cache)) { app =>
      val model = app.load(file)
      app.scene.move(model.root, Pga3dTranslator.addVector(Pga3dVector(0, -0.75, 6)).toMotor)
      for (_ <- 0 until 3) {
        app.nextFrame()
        app.draw(app.look(Pga3dMotor.id))
      }
      (light = LightBytes.of(app), notes = model.notes)
    }

  private def compare(card: VulkanPhysicalDevice, file: Path): Unit = {
    val cache = folder.resolve("cache")
    val expected = light(card, file, cache = null)
    assert(!Files.exists(cache))
    for (name <- Seq("made and kept", "out of the cache")) {
      val seen = light(card, file, cache)
      assert(seen.light.sameElements(expected.light) && seen.notes == expected.notes, name)
    }
    val prepared = TestFolders.files(cache.resolve("models")).filter(_.toString.endsWith(".model"))
    assert(prepared.size == 1)
    val bytes = Files.readAllBytes(prepared(0))
    Files.write(prepared(0), bytes.updated(bytes.length - 3, (bytes(bytes.length - 3) ^ 1).toByte))
    val again = light(card, file, cache)
    assert(again.light.sameElements(expected.light) && again.notes.size == expected.notes.size + 1)
    assert(Files.readAllBytes(prepared(0)).sameElements(bytes))
  }

  cardTest("a model of the cache gives the light of its glTF to the last bit, a spoilt one too, and without a cache nothing is written") { card =>
    compare(card, TestCarFile.write(folder.resolve("car.gltf")))
  }

  cardTest("a second start does not call a reader of the program's own, whose models of one file share their image on the card, and the light is that of a start without a cache") { card =>
    val shelf = TestShelf.write(folder.resolve("car.shelf"), "body" -> 1.5, "wheel" -> 0.4)

    def light(cache: Path | Null): (light: Array[Byte], reads: Int) = {
      val before = shelf.reads.get
      Using.resource(new ProstorApp("test", 320, 200, new HeadlessRun(100), validation = VulkanValidation.Core, card = sameAs(card), cache = cache)) { app =>
        def textures: Int = app.device.lifetimes.live.count(_.label.startsWith("textures/"))

        for (_ <- 0 until 3) emptyTurn(app)
        val atFirst = textures
        val (body, wheel) = (app.load(shelf.source("body")), app.load(shelf.source("wheel")))
        app.scene.move(body.root, Pga3dTranslator.addVector(Pga3dVector(0, -0.75, 6)).toMotor)
        app.scene.move(wheel.root, Pga3dTranslator.addVector(Pga3dVector(-1, -0.75, 5)).toMotor)
        for (_ <- 0 until 3) {
          app.nextFrame()
          app.draw(app.look(Pga3dMotor.id))
        }
        assert(body.name == "body" && body.isLoaded && wheel.isLoaded && body.notes.forall(_.contains("'lacquer'")))
        assert(textures == atFirst + 1)
        (light = LightBytes.of(app), reads = shelf.reads.get - before)
      }
    }

    val cache = folder.resolve("cache")
    val expected = light(cache = null)
    val (first, second) = (light(cache), light(cache))
    assert(expected.reads == 2 && first.reads == 2 && second.reads == 0)
    assert(first.light.sameElements(expected.light) && second.light.sameElements(expected.light))
  }

  cardTest("so is a model made in code, by its key; what fails in it is told with the key") { card =>
    var count = 0
    val ring = ModelSource("test/ring", version = 1) { _ =>
      count += 1
      TestShelf.model("ring", 1)
    }
    for (_ <- 0 until 2) {
      Using.resource(new ProstorApp("test", 64, 64, new HeadlessRun(100), validation = VulkanValidation.Core, card = sameAs(card), cache = folder.resolve("cache"))) { app =>
        val loaded = app.load(ring)
        emptyTurn(app)
        assert(loaded.isLoaded && loaded.name == "test/ring")
        val broken = app.load(ModelSource("test/broken", version = 1)(_ => throw new IllegalStateException("no such ring")))
        assert(intercept[me.kright.prostor.model.ModelException](app.nextFrame()).getMessage.nn.contains("test/broken"))
        assert(broken.failure != null)
      }
    }
    assert(count == 1)
  }

  cardTest("so does one with maps") { card =>
    val lantern = Path.of("../.tools/models/Lantern/Lantern.glb")
    if (!Files.exists(lantern)) cancel(s"there is no $lantern, run tools/models")
    compare(card, lantern)
  }

  cardTest("two files with one image take its memory on the card once, prepared now or before, closed in any order") { card =>
    val files = ArraySeq("one", "two").map(name => TestTable.write(folder.resolve(s"$name/table.gltf")))
    for (cache <- ArraySeq(null, folder.resolve("cache"), folder.resolve("cache")); gone <- files.indices) {
      Using.resource(new ProstorApp("test", 64, 64, new HeadlessRun(100), validation = VulkanValidation.Core, card = sameAs(card), cache = cache)) { app =>
        def textures: Int = {
          for (_ <- 0 until 4) emptyTurn(app)
          app.device.lifetimes.live.count(_.label.startsWith("textures/"))
        }

        val before = textures
        val models = files.map(app.load(_))
        assert(textures == before + 1)
        models(gone).close()
        assert(textures == before + 1)
        models(1 - gone).close()
        assert(textures == before)
      }
    }
  }

  cardTest("beside the loop the cache comes under its bound: what was used longest ago goes, what is used stays, and a bound that is too small is told once") { card =>
    val (old, shown) = (TestCarFile.write(folder.resolve("old.gltf")), TestTable.write(folder.resolve("shown/table.gltf")))
    val cache = folder.resolve("cache")
    light(card, old, cache)
    val told = ArrayBuffer[String]()
    val work = new HeldExecutor
    Using.resource(new ProstorApp("test", 64, 64, new HeadlessRun(100), validation = VulkanValidation.Core, card = sameAs(card), executor = work, cache = cache,
      cacheBytes = 1, tell = told += _)) { app =>
      for (_ <- 0 until 2) {
        app.load(shown)
        emptyTurn(app)
        assert(ModelCache(cache).file(ModelReaders.gltf.source(old)).toFile.exists || told.nonEmpty)
        work.runAll()
        for (_ <- 0 until 3) emptyTurn(app)
      }
      assert(told.count(_.contains("cacheBytes")) == 1)
    }
    assert(!ModelCache(cache).file(ModelReaders.gltf.source(old)).toFile.exists && ModelCache(cache).file(ModelReaders.gltf.source(shown)).toFile.exists)
  }

  cardTest("a file that was changed is shown as it is now, and one that is gone is told") { card =>
    val file = TestCarFile.write(folder.resolve("car.gltf"))
    val cache = folder.resolve("cache")
    val before = light(card, file, cache)
    Files.writeString(file, Files.readString(file).replace("[0.8, 0.04, 0.04, 1]", "[0.04, 0.8, 0.04, 1]"))
    val after = light(card, file, cache)
    assert(!after.light.sameElements(before.light) && after.light.sameElements(light(card, file, cache = null).light))
    Files.delete(file)
    assert(intercept[me.kright.prostor.model.ModelException](light(card, file, cache)).getMessage.nn.contains("there is no file"))
  }
}
