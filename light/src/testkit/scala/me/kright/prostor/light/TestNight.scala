package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.model.{Placement, SeenArea}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** far lamps alone, or behind walls, in the dark
 *
 * @param environment of which there is the air alone */
final class TestNight(compiler: ShaderCompiler, environment: Environment = TestNight.clear)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val farLamps: FarLamps = scope(new FarLamps(compiler, environment))
  val pictures: BeamPictures = scope(new BeamPictures)
  private val ofFrame = new FrameLamps
  private val dots = scope(new TestDots(compiler))

  /** @param lens metres across a ball */
  def row(place: Pga3dPoint, beam: Beam = Beam.point(1000), lens: Double = 0.01, towards: Pga3dRotor = Pga3dRotor.id): LampRow = {
    LampRow.of(me.kright.prostor.light.Lamp(beam), pictures(beam), Placement(Pga3dTranslator.addVector(place.toVectorUnsafe).geometric(towards)), SeenArea.ball(lens))
  }

  /** @param walls black triangles, whose light is not drawn */
  def draw(viewpoint: Viewpoint, picture: HdrPicture, lamps: ArraySeq[LampRow], walls: ArraySeq[Dot] = ArraySeq.empty, lampPixels: Double = 4): Unit = {
    device.queue.run("test/night") { list =>
      dots.draw(list, picture, picture.cleared, viewpoint, walls :+ TestNight.nowhere)
      ofFrame.write(list, viewpoint, lamps.size, lampPixels)(i => lamps(i))
      farLamps.draw(list, viewpoint, picture, ofFrame)
      picture.resolve(list)
    }
  }

  override def close(): Unit = scope.close()
}


object TestNight {
  val clear: Environment = new PlainEnvironment(Dot.gray(0), Dot.gray(0), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))
  /** a triangle without an area, for a list has to have one */
  private val nowhere = Dot(Pga3dPoint(0, 0, 0), radius = 0, Dot.gray(0))

  /** the turn of what shines in a direction */
  def facing(direction: Pga3dVector): Pga3dRotor = Pga3dRotor.rotation(from = Pga3dVector(0, 0, 1), to = direction)
}
