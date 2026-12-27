package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{DirectionalLight, Environment, Viewpoint}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuUntypedAddress, Pad}

import scala.collection.immutable.ArraySeq

/** @param axis   to where it shines, a unit vector
 *  @param cosine of the angle from it where the light ends, -2 for a lamp that shines to all sides */
private[smoke] final case class TestLamp(place: Pga3dPoint, candela: Double, axis: Pga3dVector = Pga3dVector.y, cosine: Double = -2) derives CanEqual {
  /** lux on what faces it, through clear air */
  def luxAt(at: Pga3dPoint): Double = {
    val way = at - place
    val share = Math.clamp(((way.normalizedByNorm antiDotI axis) - cosine) / TestLamps.soft, 0.0, 1.0)
    candela * share / way.normSquare
  }
}


/** white lamps without a grid, and a wall that hides the sun from what is beyond an `x` of the world */
private[smoke] final class TestLamps(val all: ArraySeq[TestLamp], shadeFrom: Double = 1e9) {
  def write(list: VulkanCommandList, origin: Pga3dPoint): GpuUntypedAddress = {
    val rows = list.write(all.size)(i => TestLampRow(all(i).place - origin, all(i).candela.toFloat, all(i).axis, all(i).cosine.toFloat))
    list.write(TestLampList(rows, all.size, (shadeFrom - origin.x).toFloat)).untyped
  }

  /** smoke lit by them, as an environment that needs no more calls */
  def around(smoke: SmokeEnvironment): Environment = new Environment {
    override val glsl: GlslPiece = smoke.glsl

    override def lights: ArraySeq[DirectionalLight] = smoke.lights

    override def below: Environment | Null = smoke

    override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = {
      val seen = smoke.write(list, viewpoint)
      smoke.draw(list, TestLamps.this.write(list, viewpoint.origin))
      seen
    }
  }
}


private[smoke] object TestLamps {
  /** by the cosine */
  inline val soft = 0.1

  val glsl: GlslPiece = new GlslPiece("test_lamps", ArraySeq(GpuStruct[TestLampList]),
    s"""layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer TestLampsAt { TestLampList at; };
      |int airLampCount(uvec2 light, vec3 place) { return TestLampsAt(light).at.count; }
      |vec3 airLamp(uvec2 light, vec3 place, int i, float cell, out vec3 towards, out float metres) {
      |  TestLampRow lamp = TestLampsAt(light).at.lamps.at[clamp(i, 0, TestLampsAt(light).at.count - 1)];
      |  metres = distance(lamp.place, place);
      |  towards = (lamp.place - place) / metres;
      |  return vec3(lamp.candela * clamp((dot(-towards, lamp.axis) - lamp.cosine) / $soft, 0.0, 1.0) * min(1.0 / (metres * metres), 7.8 / (cell * cell)));
      |}
      |float airSunShare(uvec2 light, vec3 place, vec3 towards, float cell) { return place.x > TestLampsAt(light).at.shadeFrom ? 0.0 : 1.0; }
      |""".stripMargin)
}


/** @param place m from the origin of the frame */
private[smoke] final case class TestLampRow(place: Pga3dVector, candela: Float, axis: Pga3dVector, cosine: Float) derives GpuStruct

private[smoke] final case class TestLampList(lamps: GpuAddress[TestLampRow], count: Int, shadeFrom: Float) derives GpuStruct
