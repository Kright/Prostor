package me.kright.prostor.remote

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.{DirectionalLight, Environment, Illuminance, PlainEnvironment, Radiance, Viewpoint}
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.{LinearColor, Material, Model, Placement, SolidMesh}
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanPhysicalDevice, VulkanValidation}

import java.util.concurrent.{CompletableFuture, TimeUnit}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** a program with its door open, and one who asks it from outside */
trait RemoteAppTests extends ProstorAppTests {
  protected val noon: Environment = new PlainEnvironment(Radiance(1000, 1000, 1000), Radiance(1000, 1000, 1000), DirectionalLight(Pga3dVector(0.4, 1, -0.5).normalizedByNorm, Illuminance(50000, 50000, 50000)))

  /** A floor and three boxes: a red one before the eye, a green one behind it, a blue one hidden by `show`. The eye is 2 m high at the middle and looks along +z. */
  protected def withYard(card: VulkanPhysicalDevice, version: String = McpProtocol.modern.head, atOnce: Boolean = true, width: Int = 320, height: Int = 180, port: Int = 0, tell: String => Unit = _ => ())
                        (body: Yard => Unit): Unit = {
    Using.resource(new ProstorApp("yard", width, height, new HeadlessRun(Int.MaxValue, loadsAtOnce = atOnce), environment = noon, validation = VulkanValidation.Core, card = sameAs(card), cache = null, tell = tell)) { app =>
      def box(name: String, x: Double, z: Double, color: LinearColor): LoadedModel = {
        val made = app.build(name)(Model(SolidMesh.box(name, -0.5, 0, -0.5, 0.5, 1, 0.5), Material(name, baseColor = color, roughness = 0.9)))
        app.scene.move(made.root, Placement.at(x, 0, z))
        made
      }

      app.build("floor")(Model(SolidMesh.box("floor", -20, -0.2, -20, 20, 0, 20), Material("stone", baseColor = LinearColor(0.4, 0.4, 0.4), roughness = 1)))
      box("red", 0, 6, LinearColor(0.7, 0.02, 0.02))
      box("green", 0, -6, LinearColor(0.02, 0.6, 0.02))
      app.scene.show(box("blue", 2, 6, LinearColor(0.02, 0.02, 0.7)).root, isShown = false)
      body(new Yard(app, version, port))
    }
  }

  /** @param version of the protocol */
  protected final class Yard(val app: ProstorApp, version: String, port: Int = 0) {
    val remote: RemoteServer = app.scope(new RemoteServer(app, port, about = "a yard with boxes", beginS = 30, answerS = 60))
    private val camera = new FlyingCamera(Pga3dPoint(0, 2, 0))
    camera.lookAt(Pga3dPoint(0, 0.5, 6))
    var look: () => Viewpoint = () => app.look(camera.pose)
    /** passes of the program */
    var passes: VulkanCommandList => Unit = _ => ()
    var turns = 0
    /** seconds of the longest [[RemoteServer.answer]] */
    var longest = 0.0

    def turn(): Unit = {
      assert(app.nextFrame())
      app.draw(look())(passes)
      val began = System.nanoTime()
      remote.answer(waitS = 0)
      longest = Math.max(longest, (System.nanoTime() - began) * 1e-9)
      turns += 1
    }

    /** what one outside does while the loop turns */
    def meanwhile[T](body: McpClient => T): T = {
      val done = CompletableFuture.supplyAsync(() => body(new McpClient(remote.address.nn, version)), task => { val _ = Thread.ofVirtual().start(task) })
      while (!done.isDone) turn()
      done.get(1, TimeUnit.SECONDS)
    }

    def ask(tool: String, arguments: String = "{}"): McpAnswer = {
      val answer = meanwhile(_.call(tool, arguments))
      assert(!answer.isError, answer.text)
      answer
    }

    def refusal(tool: String, arguments: String = "{}"): String = {
      val answer = meanwhile(_.call(tool, arguments))
      assert(answer.isError, answer.text)
      answer.text
    }
  }
}
