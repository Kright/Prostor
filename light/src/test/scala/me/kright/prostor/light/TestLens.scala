package me.kright.prostor.light

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.model.{LinearColor, Material, Mesh, Model, Placement, SeenArea}
import me.kright.prostor.scene.{LodByError, Scene}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** A lamp with a mesh for its lens, in the dark half a kilometre away, on displays side by side.
 *
 * @param mesh two metres across */
final class TestLens(compiler: ShaderCompiler, mesh: Mesh, beam: Beam, samples: Int, displays: Int = 1)(using device: VulkanDevice) extends AutoCloseable {
  private val side = 64
  private val metres = 500.0
  private val eye = Camera(Pga3dPoint(3000.4, 20, -700.7), Pga3dVector(0.3, 0.1, 1), Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(0.2, 1))
  private val viewpoint = Viewpoint(eye.eye, ArraySeq.tabulate(displays)(i => ViewGroup(eye, x = side * i, y = 0, width = side, height = side)))
  /** metres of a pixel there */
  private val pixel = metres * Math.sqrt(PictureLux.solidAngle(viewpoint.groups(0), eye, side / 2, side / 2))

  private val scope = new CloseableScope
  private val scene = scope(new Scene(compiler, TestNight.clear, HdrPicture.formats(samples), new LodByError(pixels = 1), lighting = LampLighting))
  private val pictures = scope(new BeamPictures)
  private val farLamps = scope(new FarLamps(compiler, TestNight.clear))
  private val picture = scope(new HdrPicture("test", side * displays, side, samples = samples))
  picture.exposure = 100 * pixel * pixel / beam.candela
  private val light = new FrameLamps
  private val node = scene.add(scene.load(Model(mesh, Material("lens", baseColor = LinearColor.black, emission = LinearColor(3, 0.5, 1)))), Placement.id)
  val area: SeenArea = scene.lens(node, lamp = 1)

  /** The candela that each display shows, the mean of some places between pixels.
   *
   * @param across  pixels of the lens
   * @param towards where the eye is, in the axes of the lamp
   * @param count   of the lamps, this is the second one */
  def candela(across: Double, towards: Pga3dVector, lampPixels: Double = 4, hasPoints: Boolean = true, count: Int = 2, channel: Radiance => Double = _.g): Double = {
    val places = 8
    val seen = for (i <- 0 until places) yield {
      val way = eye.towards(0.5 + 0.37 * i / side, 0.5 + 0.21 * i / side).normalizedByNorm
      val turn = Pga3dRotor.rotation(from = towards.normalizedByNorm, to = -way)
      val place = Placement(Pga3dTranslator.addVector((eye.eye + way * metres).toVectorUnsafe).geometric(turn), scale = across * pixel / 2)
      scene.move(node, place)
      device.queue.run("test/lens") { list =>
        light.write(list, viewpoint, count, lampPixels)(k => LampRow.of(Lamp(beam), pictures(beam), place, area, factor = k))
        scene.opaque(list, scene.prepass(list, scene.select(list, viewpoint), picture), light)
        if (hasPoints) farLamps.draw(list, viewpoint, picture, light)
        picture.resolve(list)
      }
      val ofDisplays = PictureLux.of(viewpoint, picture, channel)
      require(ofDisplays.forall(lux => Math.abs(lux - ofDisplays.head) <= 1e-3 * ofDisplays.head), s"$ofDisplays")
      ofDisplays.head * metres * metres
    }
    seen.sum / places
  }

  override def close(): Unit = scope.close()
}
