package me.kright.prostor.remote

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.{AppSettings, HeadlessRun, ProstorApp}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.{DirectionalLight, Illuminance, PlainEnvironment, Radiance}
import me.kright.prostor.model.*

import java.util.concurrent.CompletableFuture
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** For how long each question holds up the loop of a program of 2000 things, and how soon who asks has the answer.
 * {{{remote/Test/runMain me.kright.prostor.remote.RemoteBenchmark 2560 1440}}} */
object RemoteBenchmark {
  private inline val times = 30
  private val questions = ArraySeq(
    "picture" -> "{}", "picture" -> """{"part":[600,300,400,300]}""", "picture" -> """{"stops":1}""", "picture" -> """{"node":"box 77"}""", "picture" -> """{"node":"box 77","view":"Layers"}""",
    "pixel" -> """{"x":700,"y":400}""", "pick" -> """{"x":700,"y":400}""", "nodes" -> "{}", "explain" -> """{"node":"box 77"}""", "counts" -> "{}", "frame" -> "{}",
    "image" -> """{"image":"main/resolved"}""", "image" -> "{}", "settings" -> "{}")

  def main(args: Array[String]): Unit = {
    val noon = new PlainEnvironment(Radiance(1000, 1000, 1000), Radiance(1000, 1000, 1000), DirectionalLight(Pga3dVector(0.4, 1, -0.5).normalizedByNorm, Illuminance(50000, 50000, 50000)))
    Using.resource(new ProstorApp("benchmark", args(0).toInt, args(1).toInt, new HeadlessRun(Int.MaxValue), environment = noon, startWith = _ => AppSettings(), tell = _ => ())) { app =>
      for (i <- 0 until 2000) {
        val made = app.build(s"box $i")(Model(SolidMesh.box("box", -0.4, 0, -0.4, 0.4, 1, 0.4), Material("paint", baseColor = LinearColor(0.5, 0.4, 0.3))))
        app.scene.move(made.root, Placement.at(i % 40 - 20, 0, i / 40 + 4))
      }
      val remote = app.scope(new RemoteServer(app, port = 0))
      val camera = new FlyingCamera(Pga3dPoint(0, 5, 0))
      camera.lookAt(Pga3dPoint(0, 0, 15))

      def turn(): Double = {
        app.nextFrame()
        app.draw(app.look(camera.pose))
        val began = System.nanoTime()
        remote.answer(waitS = 0)
        (System.nanoTime() - began) * 1e-6
      }

      for (_ <- 0 until 2000) turn()
      println(s"${app.device}, ${args(0)} x ${args(1)}; nobody asks: ${Array.fill(10000)(turn()).sorted.apply(5000) * 1e6} ns\n   held, median ms   held, most ms   answered, median ms   question")
      for ((tool, arguments) <- questions) {
        val asked = CompletableFuture.supplyAsync(() => {
          val client = new McpClient(remote.address.nn, McpProtocol.modern.head)
          for (_ <- 0 until times) yield {
            val began = System.nanoTime()
            val answer = client.call(tool, arguments)
            require(!answer.isError, answer.text)
            (System.nanoTime() - began) * 1e-6
          }
        }, task => { val _ = Thread.ofVirtual().start(task) })
        val held = Array.newBuilder[Double]
        while (!asked.isDone) held += turn()
        // a turn without a piece of an answer is under a microsecond or two
        val pieces = held.result().filter(_ > 0.02).sorted
        val answered = asked.join().toArray.sorted
        println(f"${pieces(pieces.length / 2)}%15.2f ${pieces.last}%15.2f ${answered(times / 2)}%21.1f    $tool $arguments")
      }
    }
  }
}
