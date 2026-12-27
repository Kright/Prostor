package me.kright.prostor.vulkan.struct

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena

final case class Lamp(place: Pga3dVector, radius: Float, colour: LinearRgb, shadow: GpuTexture) derives GpuStruct, CanEqual

final case class LampPush(lamps: GpuAddress[Lamp], visible: GpuOutput[Int], count: Int, pad: Pad[4] = Pad()) derives GpuStruct

class GpuStructReadmeSuite extends AnyFunSuite {
  test("the example of the README") {
    val places = Array.tabulate(5)(i => Pga3dPoint(i, 0, 0))
    val colours = Array.tabulate(5)(i => LinearRgb(i, 1, 0))
    val origin = Pga3dPoint(1, 0, 0)
    val mapped = Arena.ofAuto().nn.allocate(5 * 32, 16).nn

    val lamps = GpuArray[Lamp](mapped)
    lamps.setAll(i => Lamp(places(i) - origin, radius = 5, colours(i), GpuHandle(i)))
    lamps(3) = lamps(4)
    val glsl = GpuStruct[LampPush].glsl

    assert(lamps.size == 5)
    assert(lamps(3) == Lamp(Pga3dVector(3, 0, 0), radius = 5, LinearRgb(4, 1, 0), GpuHandle(4)))
    assert(glsl.contains("struct Lamp {") && glsl.contains("LampAt lamps;") && glsl.contains("intOut visible;"))
  }
}
