package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.Displays
import me.kright.prostor.scenefile.{Layout, LayoutModel, LayoutShape, LayoutThing}
import me.kright.prostor.loading.{PartFile, WorldPart}
import me.kright.prostor.model.{Placement, SolidShape}
import me.kright.prostor.tone.Screen
import me.kright.prostor.scene.SceneLimits
import me.kright.prostor.vulkan.{VulkanAllocationTests, VulkanSignal, VulkanValidation}

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

class ProstorAppAllocationSuite extends ProstorAppTests, VulkanAllocationTests {
  cardTest("a warm turn of the loop allocates nothing: the waits, the time, the input, the steps, the picture, the text") { card =>
    Using.resource(headlessApp(card, frames = Int.MaxValue, width = 16, height = 16)) { app =>
      import app.given
      val physics = new FixedStep(1.0 / 240)
      var steps = 0L
      val viewpoint = app.look(Pga3dMotor.id)
      requireQuiet { _ =>
        app.device.queue.flush().await()
        app.nextFrame()
        physics.advance(app.dt)(steps += 1)
        app.text.line("3 of 10", y = 0.1)
        app.draw(viewpoint)(_ => ())
      }
    }
  }

  cardTest("a warm turn over two windows, one of HDR and one corrected, allocates nothing") { card =>
    Using.resource(headlessApp(card, frames = Int.MaxValue, width = 16, height = 16)) { app =>
      import app.given
      setScreen(app, Screen(VulkanSignal.Hdr10, peak = 1000))
      app.addWindow(16, 16)
      setScreen(app, Screen(gamma = 1.2, black = 0.1), window = 1)
      for (i <- 0 until 5) app.settings = app.settings.withScreen(s"of another machine $i", Screen(gamma = 1.1))
      val pace = new AppPace(app)
      app.nextFrame()
      val viewpoint = app.look(Pga3dMotor.id, Displays.row(2, width = 1, height = 1, distance = 1))
      app.draw(viewpoint)(_ => ())
      requireQuiet { _ =>
        app.device.queue.flush().await()
        app.nextFrame()
        app.text.line("3 of 10", y = 0.1, display = 0)
        pace.draw()
        app.draw(viewpoint)(_ => ())
      }
    }
  }

  cardTest("a warm turn with a grid of the floor allocates nothing") { card =>
    Using.resource(headlessApp(card, frames = Int.MaxValue, width = 16, height = 16)) { app =>
      import app.given
      app.floorGrid.isShown = true
      val viewpoint = app.look(Placement.at(0, 1, 0).pose, Displays.row(2, width = 1, height = 1, distance = 1))
      requireQuiet { _ =>
        app.device.queue.flush().await()
        app.nextFrame()
        app.draw(viewpoint)(_ => ())
      }
    }
  }

  cardTest("a world that stands and a viewer who stands allocate nothing in a frame") { card =>
    Using.resource(new ProstorApp("test", 16, 16, new HeadlessRun(Int.MaxValue, loadsAtOnce = false), validation = VulkanValidation.Core, card = sameAs(card), cache = Path.of("target", "world"),
      sceneLimits = _ => SceneLimits(geometryBytes = 8 << 20, imageBytes = 32 << 20))) { app =>
      val hill = TestHillFile.write(Path.of("target", "models", "world", "hill.gltf"))
      val parts = ArraySeq.tabulate(20)(i => app.world.add(WorldPart(s"$i", Pga3dAABB(Pga3dPoint(i, 0, 0), Pga3dPoint(i + 1, 1, 1)), PartFile(hill, Placement.at(i, 0, 0)))))
      val viewpoint = app.look(Pga3dMotor.id)
      while (!app.world.isSettled) {
        app.nextFrame()
        app.world.follow(viewpoint)
        app.draw(viewpoint)
        Thread.sleep(1)
      }
      // a plan is begun in one frame of 64
      requireAtMost(16) { _ =>
        app.world.follow(viewpoint)
        if (app.world.arrived.nonEmpty || app.world.left.nonEmpty || app.world.missing > 0) fail()
      }
      assert(parts.forall(_.isThere))
    }
  }

  cardTest("a layout that is shown once more as it is, and a thing of it that is moved by its name, allocate nothing") { card =>
    Using.resource(headlessApp(card, frames = Int.MaxValue, width = 16, height = 16)) { app =>
      val box = LayoutShape(SolidShape.Box, Pga3dVector(1, 1, 1))
      val car = Layout.empty(Path.of("target/allocation")).withModel(LayoutModel("car", "car.gltf")).withThing(LayoutThing("car", "car", Placement.at(0, 0, -50)))
      TestCarFile.write(car.fileOf(car.model("car")))
      val yard = app.stand((0 until 100).foldLeft(car)((layout, i) => layout.withThing(LayoutThing(s"box $i", box, Placement.at(i, 0, -60)))))
      val poses = ArraySeq.tabulate(100)(i => Placement.at(0.01 * i, 0, -60).pose)
      requireQuiet { i =>
        yard.show(yard.layout)
        app.scene.move(yard.node("box 7"), poses(i % poses.size))
        yard.model("car")
      }
    }
  }
}
