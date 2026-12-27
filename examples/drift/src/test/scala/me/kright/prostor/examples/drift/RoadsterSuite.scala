package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.{ExampleTests, HeadlessRun}
import me.kright.prostor.examples.street.StreetModels
import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.model.{Model, Placement}
import me.kright.prostor.view.{DirectionalLight, Illuminance, PlainEnvironment, Radiance}

import java.lang.foreign.Arena
import java.nio.charset.StandardCharsets.ISO_8859_1
import java.nio.file.{Files, Path}
import scala.collection.mutable
import scala.util.Using

class RoadsterSuite extends ExampleTests {
  private val file = Roadster.file().nn
  private lazy val model: Model = GltfReader.read(file)(using Arena.ofAuto())

  private def boxOf(isMine: String => Boolean): Pga3dAABB = {
    var box = Placement.noBox
    model.visit((place, node, part) => if (isMine(node.name)) box = box.union(place.around(part.mesh.box)))
    box
  }

  test("the file is small, and is read without a word but for the types of its materials") {
    assert(Files.size(file) < 2_500_000)
    assert(model.notes.isEmpty, model.notes.mkString("\n"))
  }

  test("it stands on its wheels, which are where the numbers of the car say, and the body is over the road") {
    for (wheel <- Roadster.wheels) {
      val box = boxOf(_ == wheel.name)
      val hub = box.min + (box.max - box.min) * 0.5
      assert(Math.abs(hub.x - wheel.x) < 0.08 && Math.abs(hub.z - wheel.z) < 0.01, s"${wheel.name} $hub")
      assert(Math.abs(box.min.y) < 0.012 && Math.abs((box.max.y - box.min.y) / 2 - Roadster.wheelRadius) < 0.012, s"${wheel.name} $box")
    }
    val body = boxOf(_ == "body")
    assert(body.min.y > 0.08 && body.max.y < 1.3 && body.max.z - body.min.z > 3.7 && Math.abs(body.max.x + body.min.x) < 0.02, body.toString)
  }

  test("what turns in it and all its lamps are there by name") {
    val turned = Seq("hub_fl", "hub_fr", "steering_wheel", "needle_rpm", "needle_speed", "mirror_left", "mirror_right", "mirror_cabin")
    val lamps = Seq("lamp", "day", "fog", "tail", "stop").flatMap(kind => Seq(s"${kind}_left", s"${kind}_right")) ++ Seq("stop_middle", "reverse", "marker_fl", "marker_fr", "marker_rl", "marker_rr")
    for (name <- turned ++ lamps) assert(model.node(name).parts.nonEmpty, name)
    for (name <- lamps) assert(model.node(name).parts.exists(_.material.emission.r > 0), name)
    assert(model.node("sprung").children.exists(_.name == "body") && !model.node("sprung").children.exists(_.name.startsWith("wheel")))
    for (name <- Seq("beam_left", "beam_right", "plate_light")) assert(model.node(name).parts.isEmpty, name)
  }

  cardTest("the tail lamps glow, the stop lamps much brighter, by day more than by night, and the beams light the road") { card =>
    val dark = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector(0, -1, 0), Illuminance(0, 0, 0)))
    val asked = Seq("braking by night" -> (2.4, true), "night" -> (2.4, false), "braking by day" -> (6e-5, true), "day" -> (6e-5, false))
    val (behind, road) = (mutable.Map[String, Double](), mutable.Map[String, Double]())
    Using.resource(exampleApp(card, new HeadlessRun(frames = 2 * asked.size), dark)) { app =>
      val car = app.load(file)
      app.build("road")(StreetModels.square(60))
      val lamps = new RoadsterLamps(app.lights, car)
      for ((name, (exposure, isBraking)) <- asked) {
        lamps.show(exposure, isBraking, isGoingBack = false)
        assert(app.nextFrame())
        app.draw(app.look(Placement.looking(Pga3dPoint(0, 0.7, -8), Pga3dPoint(0, 0.7, 0)).pose, fovY = 0.25))
        behind(name) = (for (x <- 0 until 480 by 3; y <- 60 until 210 by 3) yield app.pixel(x, y).radiance.r).sum
        assert(app.nextFrame())
        app.draw(app.look(Placement.looking(Pga3dPoint(0, 5, 14), Pga3dPoint(0, 0, 15)).pose, fovY = 0.2))
        road(name) = app.pixel(240, 135).radiance.g
      }
    }

    assert(behind("night") > 1 && behind("day") > 5 * behind("night"), behind.toString)
    for (hour <- Seq("night", "day")) assert(behind(s"braking by $hour") > 3 * behind(hour), behind.toString)
    assert(road("night") > 0.1 && Math.abs(road("day") / road("night") - 1) < 0.1, road.toString)
  }

  test("the file is found from a folder below that of the project, and is told to be absent elsewhere") {
    val project = file.getParent.nn.getParent.nn.getParent.nn
    assert(String.valueOf(Roadster.file(project.resolve("examples/src/main"))) == file.toString)
    assert(Roadster.file(Path.of("/")) == null)
  }
}
