package me.kright.prostor.examples.landscape

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.model.Placement
import me.kright.prostor.nature.RoadBridge

/** Places to look at the bridge from; `view=seat` is the word for one, B goes on to the next. */
enum BridgeView derives CanEqual {
  /** over the water: all of it at once, where the program begins */
  case Whole
  /** of a car that comes to it */
  case Seat
  /** at the end of the deck, from the bank */
  case End
  /** by the water */
  case Below
  /** the leaning bend before it, from the seat */
  case Bend
  /** 300 m off */
  case Far

  def stand(camera: FlyingCamera, on: RoadBridge): Unit = {
    val middle = on.length / 2
    val (eye, to) = this match {
      case Whole => (at(on, middle + 20, -75, 8), at(on, middle - 6, 0, -3))
      case Seat => (at(on, on.length + 25, 1.8, 1.3), at(on, middle, 1, 0))
      case End => (at(on, on.length + 3, -11, 2.5), at(on, on.length - 25, 0, -2))
      case Below => (at(on, middle - 12, -32, -13), at(on, middle + 14, 0, -3))
      case Bend => (at(on, -105, -1.8, 1.3), at(on, -55, 0, 0.6))
      case Far => (at(on, middle, 300, 45), at(on, middle, 0, 0))
    }
    val angles = Placement.anglesOf(to - eye)
    camera.position = eye
    camera.yaw = angles.yaw
    camera.pitch = angles.pitch
  }

  /** @param along metres from the beginning of the bridge
   * @param up    over the road there */
  private def at(on: RoadBridge, along: Double, aside: Double, up: Double): Pga3dPoint = {
    val road = on.line.place(on.from + along).pose
    road.origin + road.axisX * aside + Pga3dVector(0, up, 0)
  }
}
