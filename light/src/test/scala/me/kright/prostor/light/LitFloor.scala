package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.light.Lamp
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*

import java.lang.foreign.Arena
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** The light of a [[Lighting]] on a floor of 20 m by 20 m around zero, seen from above, drawn as a program draws it.
 *
 * @param executor of the [[Lighting]]
 * @param side     pixels of the picture: few are enough for who does not look at it */
final class LitFloor(compiler: ShaderCompiler, val environment: TestSuns = new TestSuns(ArraySeq.empty), settings: LightSettings = LightSettings(),
                     side: Int = 400, executor: Executor = _.run())
                    (using device: VulkanDevice, arena: Arena) extends AutoCloseable {
  private val scope = new CloseableScope
  val scene: Scene = scope(new Scene(compiler, environment, HdrPicture.formats(), new OneVersion(0), lighting = LampLighting))
  val told = ArrayBuffer[String]()
  val lights: Lighting = scope(new Lighting(compiler, scene, told += _, executor))
  val maps: LightMaps = scope(new LightMaps(lights, settings))
  private val picture = scope(new HdrPicture("test", side, side))
  picture.exposure = 10
  private var seen: HdrTestPixels | Null = null
  /** of the next frames, `scene.views` being prepared */
  var view: SceneView | Null = null

  private val floor = SolidMesh.box("floor", Pga3dAABB(Pga3dPoint(-50, -1, -50), Pga3dPoint(50, 0, 50)))
  scene.add(scene.load(Model(floor, Material("floor", baseColor = LinearColor(0.5, 0.5, 0.5), roughness = 1))), Placement.id)

  private val camera = Camera(Pga3dPoint(0, 60, 0), Pga3dVector(0, -1, 0), up = Pga3dVector(0, 0, 1), Pga3dViewWindow.symmetric(fovY = 2 * Math.atan(10.0 / 60), aspect = 1))
  val viewpoint = Viewpoint(camera, picture)

  /** @param more in the same list */
  def frame(viewpoint: Viewpoint = viewpoint, more: VulkanCommandList => Unit = _ => ()): Unit = {
    val rows = new RowsCheck(lights.rows)
    device.queue.run("test/floor") { list =>
      record(list, viewpoint)
      more(list)
      rows.keep(list, lights.rowCount)
    }.await()
    rows.require(lights.sendRows(_))
    seen = null
  }

  def record(list: VulkanCommandList, viewpoint: Viewpoint): Unit = {
    lights.update()
    val seen = scene.select(list, viewpoint)
    val light = lights.draw(list, seen, maps)
    val draws = scene.prepass(list, seen, picture)
    scene.opaque(list, draws, light)
    lights.drawFar(list, draws)
    scene.blended(list, draws, light)
    val view = this.view
    if (view != null) scene.views.draw(list, draws, view, light)
    picture.resolve(list)
  }

  /** by the last frame, it shines */
  def isMoving(lamp: PlacedLamp, stand: Int = 0): Boolean = {
    val number = lamp.first + stand
    assert(lights.frame.still.has(number) != lights.frame.moving.has(number))
    lights.frame.moving.has(number)
  }

  def frames(count: Int): Unit = for (_ <- 0 until count) frame()

  /** by the last frame, cd/m² of green */
  def nits(x: Double, z: Double, y: Double = 0): Double = {
    var pixels = seen
    if (pixels == null) {
      pixels = HdrTestPixels.of(picture)
      seen = pixels
    }
    val at = TestCameras.pictured(camera, Pga3dPoint(x, y, z))
    pixels.nits((at.x * side).toInt, (at.y * side).toInt).g
  }

  def box(name: String, low: Pga3dPoint, high: Pga3dPoint, emission: LinearColor = LinearColor.black): MeshPart = {
    MeshPart(SolidMesh.box(name, Pga3dAABB(low, high)), Material(name, baseColor = LinearColor.black, emission = emission))
  }

  def add(root: Node, places: Placement*): SceneNode = scene.add(scene.load(new Model(root, ArraySeq.empty)), FlatArray.from(places))

  override def close(): Unit = scope.close()
}


object LitFloor {
  /** what shines down */
  val down: Placement = above(0, 0)

  def above(x: Double, z: Double, y: Double = 5): Placement = facing(Pga3dVector(0, -1, 0), x, y, z)

  /** a metre above the floor, it shines up */
  def upwards(x: Double, z: Double): Placement = facing(Pga3dVector(0, 1, 0), x, 1, z)

  private def facing(direction: Pga3dVector, x: Double, y: Double, z: Double): Placement = {
    Placement(Pga3dTranslator.addVector(Pga3dVector(x, y, z)).geometric(TestNight.facing(direction)))
  }

  /** a spot of 2 m around what is 5 m below */
  val spot: Lamp = Lamp(Beam.cone(1000, inner = 0.4, outer = 0.45), LampColor.white, reach = 40)
}
