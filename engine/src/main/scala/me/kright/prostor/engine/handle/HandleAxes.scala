package me.kright.prostor.engine.handle

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.Placement

/** What a thing is moved along and turned around. */
private[engine] enum HandleAxes derives CanEqual {
  case OfWorld, OfThing
  /** up, to the right, ahead: a turn around the last is with the clock */
  case OfView

  /** Three unit vectors at right angles, right-handed. Inline, for a place that is only read from a `FlatArray` would become an object in a call. */
  inline def write(axes: FlatArray[Pga3dVector], thing: Placement, view: HandleView): Unit = this match {
    case OfWorld =>
      axes(0) = Pga3dVector(1, 0, 0)
      axes(1) = Pga3dVector(0, 1, 0)
      axes(2) = Pga3dVector(0, 0, 1)
    case OfThing =>
      val pose = thing.pose
      axes(0) = pose.axisX
      axes(1) = pose.axisY
      axes(2) = pose.axisZ
    case OfView =>
      axes(0) = view.up
      axes(1) = view.right
      axes(2) = view.forward
  }
}
