package me.kright.prostor.nature

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{AppSettings, HeadlessRun, ProstorApp, ProstorAppTests}
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.model.LinearColor
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}

import java.util.concurrent.{Executor, ForkJoinPool}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** black ground before a sky that is blue all around: what shines through it is a hole */
trait NatureTests extends ProstorAppTests {
  protected val blue = 1000.0
  protected val black: GroundLook = {
    val none = LinearColor.black
    GroundLook(none, none, none, none, none, none, none, none, none)
  }

  protected def withGround(card: VulkanPhysicalDevice, land: Land, atOnce: Boolean = true, executor: Executor = ForkJoinPool.commonPool, types: ArraySeq[MaterialType[?]] = ArraySeq.empty, hasRays: Boolean = false)
                          (body: (ProstorApp, Ground) => Unit): Unit = {
    val sky = new PlainEnvironment(Radiance(0, 0, blue), Radiance(0, 0, blue), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))
    Using.resource(new ProstorApp("test", 640, 360, new HeadlessRun(Int.MaxValue, loadsAtOnce = atOnce), environment = sky, types = Ground.types ++ types, startWith = _.nearest(AppSettings(border = 0)),
      validation = VulkanValidation.Core, card = sameAs(card), executor = executor, cache = null, hasRays = hasRays)) { app =>
      try body(app, new Ground(app, land, black))
      finally executor match {
        // a failed test leaves work in it, and the app waits for that when it is closed
        case held: HeldExecutor => held.runAll()
        case _ =>
      }
    }
  }

  protected def turn(app: ProstorApp, ground: Ground, camera: FlyingCamera, grass: Grass | Null = null, zoom: Double = 1): Unit = {
    assert(app.nextFrame())
    val view = app.look(camera.pose, zoom = zoom)
    ground.follow(view)
    if (grass != null) grass.follow(view)
    app.draw(view)
  }

  protected def over(land: Land, x: Double, z: Double, up: Double, yaw: Double = 0, pitch: Double = 0): FlyingCamera =
    new FlyingCamera(Pga3dPoint(x, land.height(x, z) + up, z), yaw, pitch)

  protected def light(app: ProstorApp): HdrTestPixels = HdrTestPixels.of(app.picture)(using app.device)

  /** a picture: the card of a Steam Deck loses one in some pictures of any land, and why is not known: nature/DESIGN.md, 3 */
  protected def samplesLost(card: VulkanPhysicalDevice): Int = if (card.name.contains("VANGOGH")) 1 else 0

  /** pixels under the horizon through which the sky is seen; one sample of four is 250 of 1000 */
  protected def holes(app: ProstorApp, firstRow: Int = 0): Int = holePlaces(app, firstRow).size

  protected def holePlaces(app: ProstorApp, firstRow: Int): IndexedSeq[(x: Int, y: Int)] = {
    val pixels = light(app)
    pixels.all.filter((x, y) => y >= firstRow && pixels.nits(x, y).b > 0.15 * blue)
  }
}
