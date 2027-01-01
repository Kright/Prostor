package me.kright.prostor.examples.city

import me.kright.prostor.engine.{ExampleTests, HeadlessRun, ProstorApp}
import me.kright.prostor.importer.TestFolders
import me.kright.prostor.loading.{PartModel, PartThing}
import me.kright.prostor.model.*
import me.kright.prostor.osm.Place
import me.kright.prostor.region.{GeoPoint, GroundPoint, Region, RegionCell}
import me.kright.prostor.scenery.{BoxLayer, CellDetail, MadeCity, Scenery, SceneryLayer, SceneryLife, ScenerySky}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}

import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** What goes wrong while somebody flies. */
class CityFailureSuite extends ExampleTests {
  private val folder = Files.createTempDirectory("prostor-city").nn
  private val place = Place.around("nowhere", GeoPoint.ofDegrees(30, -40), 2000)
  private val broken = WorldCell(0, 0, RegionCell.side)

  override def afterAll(): Unit = try super.afterAll() finally TestFolders.delete(folder)

  /** it lives, and tells of its end */
  private class Living extends SceneryLayer {
    var began, ended = 0
    override def key: String = "test"

    override def things(plan: RegionCell, detail: CellDetail): ArraySeq[PartThing] = ArraySeq.empty

    override def life(app: ProstorApp, region: Region): SceneryLife = {
      began += 1
      new SceneryLife {
        override def follow(view: Viewpoint, dt: Double, hour: Double): Unit = ()
        override def close(): Unit = ended += 1
      }
    }
  }

  private object Stillborn extends SceneryLayer {
    override def key: String = "test"
    override def things(plan: RegionCell, detail: CellDetail): ArraySeq[PartThing] = ArraySeq.empty
    override def life(app: ProstorApp, region: Region): SceneryLife = throw new IllegalStateException("no life here")
  }

  private def appOf(card: VulkanPhysicalDevice, told: ConcurrentLinkedQueue[String], frames: Int = 100_000): ProstorApp =
    new ProstorApp("test", 480, 270, new HeadlessRun(frames), panels = true, validation = VulkanValidation.Core, card = sameAs(card), cache = folder, sceneLimits = Scenery.limits, tell = told.add(_))

  private def programOf(app: ProstorApp, layers: () => ArraySeq[SceneryLayer], isForgiving: Boolean): CityProgram =
    new CityProgram(app, new ScenerySky(place.middle), _ => layers(), folder, CityOptions.read(Seq("view=above")), isForgiving)

  for ((name, layers) <- Seq[(String, Living => ArraySeq[SceneryLayer])]("whose layer has no life" -> (living => ArraySeq(living, Stillborn)), "without layers" -> (_ => throw new IllegalStateException("no life here"))))
    cardTest(s"a city $name does not come, and the one that is shown stays") { card =>
      val told = new ConcurrentLinkedQueue[String]
      val living = new Living
      Using.resource(appOf(card, told, frames = 3)) { app =>
        var next: () => ArraySeq[SceneryLayer] = () => ArraySeq(new BoxLayer)
        val program = programOf(app, () => next(), isForgiving = true)
        program.show(MadeCity(side = 1000, housesInCell = 1), place)
        val before = program.city
        assert(before != null && program.word.isEmpty)

        next = () => layers(living)
        program.show(MadeCity(side = 1000, housesInCell = 2), place)
        assert(program.city eq before)
        assert(program.word.contains("no life here") && living.began == living.ended, program.word)
        program.fly()
        assert(app.frames.history.length > 0)
      }
    }

  cardTest("an error in a frame, while cells are on their way to the card, closes the city before the card") { card =>
    val told = new ConcurrentLinkedQueue[String]
    for (_ <- 0 until 5) {
      val failure = intercept[ModelException](Using.resource(appOf(card, told)) { app =>
        val program = programOf(app, () => ArraySeq(new BoxLayer((cell, detail) => cell == broken && detail == CellDetail.Far)), isForgiving = false)
        program.show(MadeCity(side = 8000, housesInCell = 1), place)
        program.fly()
      })
      assert(failure.getMessage.nn.contains("a roof without a house") && failure.getSuppressed.nn.isEmpty)
    }
  }
}
