package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import me.kright.prostor.view.{ClearNoon, Environment}
import me.kright.prostor.scenefile.{Layout, LayoutMaterial, LayoutShape, LayoutThing}
import me.kright.prostor.light.LightSettings
import me.kright.prostor.model.{LinearColor, Placement, SolidShape}
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}

import java.nio.file.{Files, Path}
import java.util.concurrent.Executor
import scala.util.Using

/** things of a layout that are shapes */
class StandingShapesSuite extends ProstorAppTests {
  private val none = Layout.empty(Path.of(""))
  private val cube = LayoutShape(SolidShape.Box, Pga3dVector(1, 1, 1))

  private def shapesApp(card: VulkanPhysicalDevice): ProstorApp =
    new ProstorApp("test", 160, 90, new HeadlessRun(1000), validation = VulkanValidation.Core, card = sameAs(card), cache = null, environment = ClearNoon(), startWith = _ => AppSettings(light = LightSettings(sun = null)))

  private def turn(app: ProstorApp): Unit = {
    assert(app.nextFrame())
    app.draw(app.look(Pga3dMotor.id))
  }

  private def pixels(app: ProstorApp): Array[Byte] = {
    turn(app)
    val file = Files.createTempFile("prostor-shapes", ".png")
    app.savePng(file)
    try Files.readAllBytes(file) finally Files.delete(file)
  }

  private def freshPicture(card: VulkanPhysicalDevice, layout: Layout): Array[Byte] = Using.resource(shapesApp(card)) { app =>
    app.stand(layout)
    pixels(app)
  }

  cardTest("a shape goes over into any other, a model's thing into a shape and back, and stands as a fresh one; its grid is seen") { card =>
    val start = none.withThing(LayoutThing("wall", cube, Placement.at(0, -0.5, 5, yaw = 0.4)))
    def as(shape: LayoutShape): Layout = start.withThing(start.thing("wall").copy(shape = shape))
    val others = SolidShape.values.toVector.map(kind => as(LayoutShape(kind, Pga3dVector(1.5, 1, 0.7)))) ++ Vector(
      as(cube.copy(hasGrid = true)), as(cube.copy(material = LayoutMaterial(LinearColor(0.7, 0.05, 0.05), roughness = 0.2))), as(cube).withThing(start.thing("wall").copy(shape = null)))
    val ofStart = freshPicture(card, start)
    Using.resource(shapesApp(card)) { app =>
      val yard = app.stand(start)
      assert(pixels(app).sameElements(ofStart))
      val node = yard.node("wall")
      for (next <- others) {
        val fresh = freshPicture(card, next)
        assert(!fresh.sameElements(ofStart), next.text)
        yard.show(next)
        assert(pixels(app).sameElements(fresh), next.text)
        yard.show(start)
        assert(pixels(app).sameElements(ofStart) && (yard.node("wall") eq node), s"${next.text}, and back")
      }
    }
  }

  cardTest("equal shapes are one mesh, a stretched copy gets its own, and those of a drag leave nothing behind them") { card =>
    Using.resource(shapesApp(card)) { app =>
      val yard = app.stand(none.withThing(LayoutThing("a", cube, Placement.at(-1, 0, 5))).withThing(LayoutThing("b", cube.copy(size = Pga3dVector(1, 1, 1)), Placement.at(1, 0, 5))))
      def materialOf(thing: String) = yard.node(thing).children(0).parts(0).material
      turn(app)
      assert(materialOf("a") eq materialOf("b"))

      def used: Seq[Long] = app.scene.memory.map(_.used)
      val before = used
      val start = yard.layout
      for (step <- 1 to 100) {
        yard.show(start.withThing(start.thing("b").copy(shape = cube.copy(size = Pga3dVector(1 + step * 0.1, 1, 1), hasGrid = true))))
        assert(!(materialOf("a") eq materialOf("b")))
        if (step % 10 == 0) turn(app)
      }
      yard.show(start)
      assert(materialOf("a") eq materialOf("b"))
      for (_ <- 0 until 5) turn(app)
      assert(used == before)
    }
  }

  cardTest("a stretched and turned ball is picked where it is seen, and nowhere else") { card =>
    Using.resource(shapesApp(card)) { app =>
      val yard = app.stand(none.withThing(LayoutThing("egg", LayoutShape(SolidShape.Ball, Pga3dVector(4, 1, 0.5)), Placement.at(0, -0.5, 6, bank = 0.5))))
      turn(app)
      val egg = yard.node("egg")
      val pose = Placement.at(0, -0.5, 6, bank = 0.5).pose
      for ((along, isHit) <- Seq((0.0, true), (1.8, true), (-1.8, true), (2.2, false)); (across, isInside) <- Seq((0.0, true), (0.9, false), (-0.9, false))) {
        val point = pose.origin + pose.axisX * along + pose.axisY * (across + 0.5)
        val at = app.look(Pga3dMotor.id).onDisplay(point).nn
        assert(app.pick(at.x * 160, at.y * 90).exists(hit => hit.pixels == 0 && (hit.node.root eq egg)) == (isHit && isInside), s"$along along it and $across beside it")
      }
    }
  }
}
