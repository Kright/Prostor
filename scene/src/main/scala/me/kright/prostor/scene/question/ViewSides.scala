package me.kright.prostor.scene.question

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.view.ViewGroup
import me.kright.prostor.scene.{CullView, ViewKind, ViewSide}

import scala.collection.immutable.ArraySeq

/** On which side of a view something is, by the planes that culling has.
 *
 * @param origin of the viewpoint */
private[scene] final class ViewSides(group: ViewGroup, origin: Pga3dPoint) {
  private val eyes = CullView.of(ArraySeq(group), origin, ViewKind.Display)

  /** the one that `ball` is the farthest beyond, for the eye that is the nearest to seeing it */
  def sideOf(ball: Pga3dSphere): ViewSide = ViewSide.fromOrdinal(farthest(nearestEye(ball), ball))

  /** metres from `ball` to the view across [[sideOf]], below 0 if it reaches inside */
  def metresTo(ball: Pga3dSphere): Double = {
    val eye = nearestEye(ball)
    metresBeyond(eye, farthest(eye, ball), ball)
  }

  private def nearestEye(ball: Pga3dSphere): CullView = {
    var nearest = eyes(0)
    FastRange.cfor(1, _ < eyes.length, _ + 1) { i =>
      if (metresBeyond(eyes(i), farthest(eyes(i), ball), ball) < metresBeyond(nearest, farthest(nearest, ball), ball)) nearest = eyes(i)
    }
    nearest
  }

  private def farthest(eye: CullView, ball: Pga3dSphere): Int = {
    var side = 0
    FastRange.cfor(1, _ < ViewSides.count, _ + 1)(i => if (metresBeyond(eye, i, ball) > metresBeyond(eye, side, ball)) side = i)
    side
  }

  private def metresBeyond(eye: CullView, side: Int, ball: Pga3dSphere): Double =
    -((ball.center - origin).toPointUnsafe v eye.planes.elements(side)) - ball.r
}


private[scene] object ViewSides {
  val count: Int = ViewSide.values.length
}
