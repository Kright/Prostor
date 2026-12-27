package me.kright.prostor.remote

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.{HeadlessRun, ProstorApp}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.model.Placement

import java.util.concurrent.CompletableFuture
import scala.collection.immutable.ArraySeq
import scala.util.Using

class RemoteReadmeSuite extends RemoteAppTests {
  /** @param ask what one outside does; the program ends after it */
  private def play(app: ProstorApp, port: Int)(ask: McpClient => Unit): Unit = {
    val car = app.scene.node("red")
    val camera = new FlyingCamera(Pga3dPoint(0, 2, 0))

    val remote = app.scope(new RemoteServer(app, port, about = "a race on a wet road; the cars are `car 1` to `car 8`"))

    val x = RemoteParameter.number("x", "metres to the right of the start", -100, 100, isRequired = true)
    remote.add(RemoteTool("place_car", "Puts the first car x metres from the start, standing still. Answers where it is.", ArraySeq(x), changes = true) { asked =>
      app.scene.move(car, Placement.at(asked(x), 0, 6))
      RemoteAnswer(s"it is at ${asked(x)} 0 6")
    })

    val asked = CompletableFuture.runAsync(() => ask(new McpClient(remote.address.nn, McpProtocol.modern.head)), task => { val _ = Thread.ofVirtual().start(task) })
    while (app.nextFrame() && !asked.isDone) {
      app.draw(app.look(camera.pose))
      remote.answer()                                              // after the draw
    }
    asked.join()
  }

  cardTest("the listings of the README") { card =>
    withYard(card) { yard =>
      play(yard.app, port = 0) { client =>
        assert(client.call("place_car", """{"x":3}""").text == "it is at 3.0 0 6")
        assert(client.call("nodes").text.contains("red at 3 0 6"))
      }
    }
  }

  cardTest("the first program opens its door by an option and ends") { _ =>
    hello("--headless", "3", "--remote")
  }
}


@main def hello(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  Using.resource(new ProstorApp("Hello", 1280, 720, run))(playHello(_, isRemote = own.contains("--remote")))
}

def playHello(app: ProstorApp, isRemote: Boolean): Unit = {
  val remote = if (isRemote) app.scope(new RemoteServer(app)) else null
  val camera = new FlyingCamera(Pga3dPoint(0, 2, -5))
  while (app.nextFrame()) {
    app.draw(app.look(camera.pose))
    if (remote != null) remote.answer()
  }
}
