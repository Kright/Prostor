package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import me.kright.prostor.engine.layout.StandingLayout
import me.kright.prostor.scenefile.*
import me.kright.prostor.view.{ClearNoon, Environment}
import me.kright.prostor.light.LightSettings
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.model.{LinearColor, ModelException, Placement, SolidShape}
import me.kright.prostor.sky.{EarthSky, Heavens}
import me.kright.prostor.vulkan.*

import java.nio.file.{Files, Path}
import java.util.concurrent.{Executor, ForkJoinPool}
import scala.collection.immutable.SortedMap
import scala.collection.mutable.ArrayBuffer
import scala.util.{Random, Using}

/** layouts that stand in a scene and become others */
class StandingLayoutSuite extends ProstorAppTests {
  private val folder = Path.of("target", "layouts")
  private lazy val carFile = TestCarFile.write(folder.resolve("props/car.gltf"))
  private val first =
    """{"layout":1}
      |{"model":"blue car","file":"props/car.gltf","materials":{"paint":{"color":[0.02,0.02,0.8]}}}
      |{"model":"car","file":"props/car.gltf"}
      |{"thing":"car-a","model":"car","at":[-3,-2,12],"yaw":0.3}
      |{"thing":"car-b","model":"car","at":[1,-2,14]}
      |{"thing":"slab","box":[60,1,60],"material":{"color":[0.3,0.3,0.3],"roughness":0.9},"at":[0,-3,10]}
      |{"thing":"start","at":[0,0,5],"own":{"kind":"start"}}
      |""".stripMargin

  /** its maps depend on what was drawn before by a pixel or two on llvmpipe */
  private val withoutSun = AppSettings(light = LightSettings(sun = null))

  private def layoutOf(text: String): Layout = {
    carFile
    Layout.parse(text, folder)
  }

  private def layoutApp(card: VulkanPhysicalDevice, executor: Executor = ForkJoinPool.commonPool, loadsAtOnce: Boolean = true, tell: String => Unit = _ => (),
                        environment: Environment = ClearNoon()): ProstorApp =
    settled(new ProstorApp("test", 160, 90, new HeadlessRun(1000, loadsAtOnce = loadsAtOnce), validation = VulkanValidation.Core, card = sameAs(card), executor = executor, cache = null,
      tell = tell, environment = environment, startWith = _ => withoutSun), executor)

  private def turn(app: ProstorApp): Unit = {
    assert(app.nextFrame())
    app.draw(app.look(Pga3dMotor.id))
  }

  private def pictureOf(card: VulkanPhysicalDevice, layout: Layout): Array[Byte] = Using.resource(layoutApp(card)) { app =>
    app.stand(layout)
    turn(app)
    pixels(app)
  }

  private def pixels(app: ProstorApp): Array[Byte] = {
    val file = Files.createTempFile("prostor-scenefile", ".png")
    try {
      app.savePng(file)
      Files.readAllBytes(file)
    } finally Files.delete(file)
  }

  /** the colour of the material of what stands there */
  private def paintOf(yard: StandingLayout, thing: String): Double = {
    val body = yard.node(thing).node("body")
    body.parts(0).material.value.baseColor.r
  }

  cardTest("show(next) gives the picture that a fresh stand of `next` gives, whatever is changed, and back") { card =>
    val before = layoutOf(first)
    val steps = Vector[(String, Layout => Layout)](
      "a thing is moved" -> (_.moved("car-a", Placement.at(-2, -2, 9, yaw = 1, scale = 0.5))),
      "a thing is added" -> (layout => layout.withThing(LayoutThing("car-c", "blue car", Placement.at(4, -2, 12)))),
      "a thing is taken away" -> (_.withoutThing("car-b")),
      "a thing is of another model" -> (layout => layout.withThing(layout.thing("car-b").copy(model = "blue car"))),
      "a model is painted" -> (layout => layout.withModel(LayoutModel("car", "props/car.gltf", materials = SortedMap("paint" -> LayoutMaterial(LinearColor(0, 0.7, 0)))))),
      "a box is of another size and colour" -> (layout => layout.withThing(layout.thing("slab").copy(shape = LayoutShape(SolidShape.Box, Pga3dVector(8, 2, 8))))),
      "a car is a box now" -> (layout => layout.withThing(layout.thing("car-b").copy(model = null, shape = LayoutShape(SolidShape.Box, Pga3dVector(1, 2, 3))))),
      "all but the slab is gone" -> (layout => layout.things.keys.filter(_ != "slab").foldLeft(layout)(_.withoutThing(_)).withoutModel("car").withoutModel("blue car")))

    val ofBefore = pictureOf(card, before)
    Using.resource(layoutApp(card)) { app =>
      val yard = app.stand(before)
      turn(app)
      assert(pixels(app).sameElements(ofBefore))
      var all = before
      for ((what, step) <- steps) {
        val next = step(before)
        val fresh = pictureOf(card, next)
        assert(!fresh.sameElements(ofBefore), what)
        yard.show(next)
        turn(app)
        assert(pixels(app).sameElements(fresh), what)
        yard.show(before)
        turn(app)
        assert(pixels(app).sameElements(ofBefore), s"$what, and back")
      }
      yard.close()
      turn(app)
      assert(app.scene.roots.isEmpty && app.pixel(80, 45).isBackground && yard.isClosed)
      yard.close()
      intercept[IllegalStateException](yard.show(before))
    }
  }

  cardTest("things of one model share it, and a model with another paint does not colour the others") { card =>
    Using.resource(layoutApp(card)) { app =>
      val yard = app.stand(layoutOf(first).withThing(LayoutThing("car-c", "blue car", Placement.at(4, -2, 12))))
      def materialOf(thing: String) = yard.node(thing).node("body").parts(0).material
      assert((materialOf("car-a") eq materialOf("car-b")) && !(materialOf("car-a") eq materialOf("car-c")))
      assert(paintOf(yard, "car-a") == 0.8 && paintOf(yard, "car-c") == 0.02)

      yard.show(yard.layout.withModel(LayoutModel("blue car", "props/car.gltf")))
      assert(paintOf(yard, "car-c") == 0.8, "what is not changed any more is as in the file")
      yard.show(layoutOf(first.replace("0.02,0.02,0.8", "0.5,0,0")).withThing(yard.layout.thing("car-c")))
      assert(paintOf(yard, "car-c") == 0.5 && paintOf(yard, "car-a") == 0.8)
    }
  }

  cardTest("what is the same is not touched: nodes stay, a file read anew loads nothing, and a thing that the program has moved stays until its line changes") { card =>
    Using.resource(layoutApp(card)) { app =>
      val yard = app.stand(layoutOf(first))
      val (node, body) = (yard.node("car-a"), yard.node("car-a").node("body"))
      val driven = Placement.at(0, 10, 0)
      app.scene.move(node, driven)

      yard.show(layoutOf(first).moved("car-b", Placement.at(0, 0, 0)))
      assert((yard.node("car-a") eq node) && (node.node("body") eq body) && node.places(0) == driven)
      yard.show(yard.layout.withThing(yard.layout.thing("car-a").copy(group = "cars")))
      assert(node.places(0) == driven)
      yard.show(yard.layout.moved("car-a", Placement.at(1, 2, 3)))
      assert((yard.node("car-a") eq node) && node.places(0) == Placement.at(1, 2, 3))
      yard.show(yard.layout.withThing(yard.layout.thing("car-a").copy(model = null, shape = yard.layout.thing("slab").shape)))
      assert((yard.node("car-a") eq node) && !body.isInScene)
    }
  }

  cardTest("magenta boxes stand where models are awaited, and the layout may change meanwhile") { card =>
    val executor = new HeldExecutor
    Using.resource(layoutApp(card, executor, loadsAtOnce = false)) { app =>
      val yard = app.stand(layoutOf(first).withoutThing("slab"))
      def standsFor(thing: String): String = yard.node(thing).children(0).name
      turn(app)
      val node = yard.node("car-a")
      assert(standsFor("car-a") == "placeholder" && node.isAwaited && yard.model("car") == null && app.loading.isGoingOn)
      assert(app.explain(node).toString.contains("not loaded yet"))

      yard.show(yard.layout.withoutThing("car-b").withThing(yard.layout.thing("car-a").copy(model = "blue car")).withoutModel("car"))
      TestCarFile.write(folder.resolve("props/taxi.gltf"))
      yard.show(yard.layout.withModel(LayoutModel("blue car", "props/taxi.gltf")))
      turn(app)
      executor.runAll()
      turn(app)
      assert((yard.node("car-a") eq node) && standsFor("car-a") == "taxi.gltf" && !node.isAwaited && yard.model("blue car") != null && node.children.size == 1)
      assert(app.scene.roots.map(_.name).toSet == Set("car-a", "start"))
    }
  }

  cardTest("a model that is gone is thrown by nextFrame with its file, or taken by onFailure with its name: the others stand, the boxes stay, and the lines are kept") { card =>
    val text = first.replace("\"car\",\"file\":\"props/car.gltf\"", "\"car\",\"file\":\"props/gone.gltf\"")
    Using.resource(layoutApp(card)) { app =>
      app.stand(layoutOf(text))
      val thrown = intercept[ModelException](app.nextFrame())
      assert(String.valueOf(thrown.getMessage).contains("gone.gltf"))
    }
    Using.resource(layoutApp(card)) { app =>
      val failed = ArrayBuffer[String]()
      val yard = app.stand(layoutOf(text)).onFailure((model, why) => failed += s"$model: ${why.file}")
      turn(app)
      turn(app)
      assert(failed.size == 1 && failed(0).startsWith("car: ") && failed(0).endsWith("gone.gltf"))
      assert(yard.node("car-a").children(0).name == "placeholder" && yard.node("slab").children(0).name == "box" && yard.layout.text == text)
      assert(app.explain(yard.node("car-a")).toString.contains("gone.gltf"))

      yard.show(layoutOf(first))
      turn(app)
      assert(yard.node("car-a").children(0).name == "car.gltf" && failed.size == 1)
      yard.show(layoutOf(text))
      turn(app)
      assert(yard.node("car-a").children(0).name == "placeholder" && failed.size == 2)
    }
  }

  for (isCached <- Seq(false, true)) {
    cardTest(s"a file that is written again is read again, ${if (isCached) "out of a cache too" else "without a cache"}: things stay, with their paint and lamps, and one that is cut short leaves what stood before") { card =>
      val props = Files.createTempDirectory(Files.createDirectories(folder), "written")
      val file = TestCarFile.write(props.resolve("props/car.gltf"))
      val text = Files.readString(file)
      val cache = if (isCached) props.resolve("cache") else null
      Using.resource(new ProstorApp("test", 160, 90, new HeadlessRun(1000), validation = VulkanValidation.Core, card = sameAs(card), cache = cache, startWith = _ => withoutSun)) { app =>
        val failed = ArrayBuffer[String]()
        val lamps = """"file":"props/car.gltf","lamps":[{"node":"wheel_fl","candela":100}]"""
        val yard = app.stand(Layout.parse(first.replaceFirst("\"file\":\"props/car.gltf\"(?=})", lamps), props)).onFailure((model, why) => failed += s"$model: ${why.problem}")
        def readChanged(): Unit = {
          yard.readChanged()
          turn(app)
        }
        turn(app)
        val (node, model) = (yard.node("car-a"), yard.model("car"))
        readChanged()
        assert((yard.model("car") eq model) && paintOf(yard, "car-a") == 0.8 && app.lights.count == 2)

        Files.writeString(file, text.replace("0.8, 0.04, 0.04, 1", "0.125, 0.5, 0.04, 1"))
        readChanged()
        val second = yard.model("car")
        assert(!(second eq model) && (yard.node("car-a") eq node) && node.children.size == 1 && paintOf(yard, "car-a") == 0.125 && paintOf(yard, "car-b") == 0.125)
        turn(app)
        assert((0 until app.lights.count).count(app.lights.candela(_, 0, 0, 1) > 0) == 2 && yard.failure("car") == null && failed.isEmpty)

        Files.writeString(file, text.take(700))
        readChanged()
        readChanged()
        assert((yard.model("car") eq second) && paintOf(yard, "car-a") == 0.125 && failed.size == 1 && yard.failure("car") != null)
        assert(app.explain(node).toString.contains("written again"))

        Files.writeString(file, text)
        readChanged()
        assert(paintOf(yard, "car-a") == 0.8 && failed.size == 1 && yard.failure("car") == null)
        assert(app.scene.roots.map(_.name).toSet == yard.layout.things.keySet)
      }
    }
  }

  cardTest("a file that was not there is read when it comes, one beside the model too") { card =>
    val props = Files.createTempDirectory(Files.createDirectories(folder), "missing")
    Using.resource(layoutApp(card)) { app =>
      val failed = ArrayBuffer[String]()
      val yard = app.stand(Layout.parse(first, props).withoutThing("car-b")).onFailure((_, why) => failed += String.valueOf(why.problem))
      def readChanged(): Unit = {
        yard.readChanged()
        turn(app)
      }
      turn(app)
      readChanged()
      assert(failed.size == 1 && failed(0).contains("no file"))

      val file = TestCarFile.write(props.resolve("props/car.gltf"))
      val text = Files.readString(file)
      val data = "data:application/octet-stream;base64,([^\"]*)".r
      Files.writeString(file, data.replaceFirstIn(text, "car.bin"))
      readChanged()
      readChanged()
      assert(failed.size == 2 && failed(1).contains("car.bin"))
      Files.write(props.resolve("props/car.bin"), java.util.Base64.getDecoder.decode(data.findFirstMatchIn(text).get.group(1)))
      readChanged()
      assert(failed.size == 2 && paintOf(yard, "car-a") == 0.8)
    }
  }

  cardTest("what stands stays while its file is read again, and a file that is written meanwhile is read once more") { card =>
    val props = Files.createTempDirectory(Files.createDirectories(folder), "meanwhile")
    val file = TestCarFile.write(props.resolve("props/car.gltf"))
    val text = Files.readString(file)
    val executor = new HeldExecutor
    Using.resource(layoutApp(card, executor, loadsAtOnce = false)) { app =>
      val yard = app.stand(Layout.parse(first, props))
      def readChanged(): Unit = {
        yard.readChanged()
        turn(app)
      }
      turn(app)
      executor.runAll()
      turn(app)
      val body = yard.node("car-a").node("body")
      Files.writeString(file, text.replace("0.8, 0.04, 0.04, 1", "0.125, 0.5, 0.04, 1"))
      readChanged()
      readChanged()
      assert(executor.held.size == 1 && body.isInScene && paintOf(yard, "car-a") == 0.8)
      executor.runAll()
      Files.writeString(file, text.replace("0.8, 0.04, 0.04, 1", "0.25, 0.5, 0.0625, 1"))
      turn(app)
      assert(!body.isInScene && paintOf(yard, "car-a") == 0.125)
      readChanged()
      executor.runAll()
      turn(app)
      assert(paintOf(yard, "car-a") == 0.25)
      Files.writeString(file, text)
      readChanged()
      yard.close()
      executor.runAll()
      turn(app)
      assert(app.scene.roots.isEmpty)
    }
  }

  cardTest("a material and a node of a lamp that a file has no more are told with the names there are, and all else is shown") { card =>
    val told = ArrayBuffer[String]()
    Using.resource(layoutApp(card, tell = told += _)) { app =>
      val text = first.replace("\"car\",\"file\":\"props/car.gltf\"", "\"car\",\"file\":\"props/car.gltf\",\"materials\":{\"wood\":{}},\"lamps\":[{\"node\":\"lantern\",\"candela\":100},{\"node\":\"wheel_fl\",\"candela\":100}]")
      val yard = app.stand(layoutOf(text))
      turn(app)
      assert(told.count(line => line.contains("'car'") && line.contains("'wood'") && line.contains("paint, rubber")) == 1)
      assert(told.count(line => line.contains("'car'") && line.contains("'lantern'") && line.contains("wheel_fl")) == 1)
      assert(app.lights.count == 2 && yard.layout.text == text)
    }
  }

  cardTest("each thing of a model has its lamps, which come and go with it and change with their line") { card =>
    Using.resource(layoutApp(card)) { app =>
      val lamps = """"lamps":[{"node":"wheel_fl","candela":100,"kelvin":2700,"outer":1.3},{"candela":50,"reach":4}]"""
      val yard = app.stand(layoutOf(first.replace("\"car\",\"file\":\"props/car.gltf\"", s"\"car\",\"file\":\"props/car.gltf\",$lamps")))
      turn(app)
      assert(app.lights.count == 4 && app.lights.nameOf(0).contains("wheel_fl"))
      assert(app.lights.candela(0, 0, 0, 1) > 90 || app.lights.candela(1, 0, 0, 1) > 90)

      yard.show(yard.layout.withoutThing("car-b"))
      turn(app)
      turn(app)
      assert((0 until app.lights.count).count(app.lights.candela(_, 0, 0, 1) > 0) == 2)
      val car = yard.layout.model("car")
      yard.show(yard.layout.withModel(car.copy(lamps = car.lamps.map(_.copy(candela = 70)))))
      turn(app)
      turn(app)
      assert((0 until app.lights.count).map(app.lights.candela(_, 0, 0, 1)).filter(_ > 0).forall(candela => Math.abs(candela - 70) < 7))
      yard.show(yard.layout.withModel(car.copy(lamps = car.lamps.take(0))))
      turn(app)
      turn(app)
      assert(app.lights.count == 0)
    }
  }

  cardTest("the sky of a layout is that of an EarthSky, and who has no such sky is told") { card =>
    val text = first.replace("{\"layout\":1}\n", "{\"layout\":1}\n{\"sky\":{\"latitude\":0.97,\"day\":172,\"hour\":17}}\n")
    val told = ArrayBuffer[String]()
    val sky = new EarthSky(Heavens.over(latitude = 0, dayOfYear = 1, solarHour = 12))
    Using.resource(layoutApp(card, tell = told += _, environment = sky)) { app =>
      val yard = app.stand(layoutOf(text))
      assert(sky.heavens.sun == Heavens.over(0.97, 172, 17).sun && told.isEmpty)
      yard.show(yard.layout.withSky(LayoutSky(0.97, 172, 20)))
      assert(sky.heavens.sun == Heavens.over(0.97, 172, 20).sun)
    }
    Using.resource(layoutApp(card, tell = told += _)) { app =>
      app.stand(layoutOf(text))
      assert(told.size == 1 && told(0).contains("EarthSky"))
    }
  }

  cardTest("a layout of the same names in another folder has the files of that one") { card =>
    TestCarFile.write(folder.resolve("other/props/car.gltf"))
    Using.resource(layoutApp(card)) { app =>
      val yard = app.stand(layoutOf(first))
      val before = yard.model("car")
      yard.show(Layout.parse(first, folder.resolve("other")))
      assert(!(yard.model("car") eq before) && yard.node("car-a").children.size == 1)
    }
  }

  cardTest("a random walk of changes stands as a fresh one, and names that are not there are refused") { card =>
    val random = new Random(4)
    val start = layoutOf(first)
    def place(): Placement = Placement.at(random.between(-5.0, 5.0), random.between(-3.0, 0.0), random.between(8.0, 20.0), random.nextDouble())
    def change(layout: Layout): Layout = {
      val things = layout.things.keys.toVector
      val models = layout.models.keys.toVector
      random.nextInt(4) match {
        case 0 => layout.withThing(LayoutThing(layout.newName("thing", random), models(random.nextInt(models.size)), place()))
        case 1 if things.size > 3 => layout.withoutThing(things(random.nextInt(things.size)))
        case 2 =>
          val thing = layout.thing(things(random.nextInt(things.size)))
          layout.withThing(if (random.nextBoolean()) thing.copy(model = models(random.nextInt(models.size)), shape = null)
            else thing.copy(model = null, shape = LayoutShape(SolidShape.Box, Pga3dVector(1, 1 + random.nextInt(3), 1))))
        case _ => layout.moved(things(random.nextInt(things.size)), place())
      }
    }
    Using.resource(layoutApp(card)) { app =>
      val yard = app.stand(start)
      var last = start
      for (_ <- 0 until 60) {
        for (_ <- 0 until random.nextInt(4)) last = change(last)
        yard.show(last)
        assert(app.scene.roots.map(_.name).sorted == last.things.keys.toVector)
        for (thing <- last.things.valuesIterator) {
          val node = yard.node(thing.name)
          assert(node.places(0) == thing.place && node.children.size == (if (thing.isPlace) 0 else 1))
        }
      }
      turn(app)
      assert(pixels(app).sameElements(pictureOf(card, last)))
      assert(String.valueOf(intercept[NoSuchElementException](yard.node("nobody")).getMessage).contains("'nobody'"))
      assert(String.valueOf(intercept[NoSuchElementException](yard.model("nobody")).getMessage).contains("blue car, car"))
    }
  }
}
