package me.kright.prostor.engine

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.DeafThread

import java.lang.foreign.Arena
import scala.util.Using

class AppClosingSuite extends ProstorAppTests {
  private def box(using Arena): Mesh = SolidMesh.box("box", Pga3dAABB(Pga3dPoint(-1, -1, 4), Pga3dPoint(1, 1, 6)))

  private def lineOf(count: Int): FlatArray[Placement] = FlatArray.tabulate(count)(i => Placement.at(0.1 * i, 0, 10))

  cardTest("models, live meshes, crowds and lists come and go in a loop that waits for no other thread of the JVM") { card =>
    given Arena = Arena.ofAuto()

    // with validation on mapped memory is guarded, and its close waits
    Using.resource(new ProstorApp("test", 80, 60, new HeadlessRun(10_000), card = sameAs(card), cache = null)) { app =>
      def loaded(): LoadedModel = {
        val model = app.build("box")(Model(box, Material("red")))
        while (!model.isLoaded) emptyTurn(app)
        model
      }

      /** @param crowd more than any time before, for memory grows then */
      def play(models: Seq[LoadedModel], crowd: Int): Unit = {
        val nodes = app.scene.add(models.head.model.nn, lineOf(crowd))
        for (model <- models) {
          val flag = app.scene.live(box, Material("cloth"), Pga3dMotor.id)
          emptyTurn(app)
          app.scene.update(flag)
          emptyTurn(app)
          flag.close()
          if (model eq models.last) app.scene.remove(nodes)
          model.close()
          emptyTurn(app)
        }
        for (_ <- 0 until 5) emptyTurn(app)
      }

      for (i <- 1 to 5) play(Seq.fill(4)(loaded()), crowd = 100 * i)
      // the JVM itself stops all threads now and then
      val isFree = Iterator.range(1, 5).exists { i =>
        val models = Seq.fill(4)(loaded())
        Using.resource(new DeafThread(seconds = 3)) { other =>
          play(models, crowd = 1000 * i)
          other.isDeaf
        }
      }
      assert(isFree)
    }
  }
}
