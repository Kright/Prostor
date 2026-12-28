package me.kright.prostor.examples.town

import me.kright.gametools.pga3d.Pga3dPoint

import scala.collection.immutable.ArraySeq

/** @param path the middle of the road, from crossing to crossing */
final case class TownStreet(kind: StreetKind, path: ArraySeq[Pga3dPoint]) {
  def goes(from: Pga3dPoint, to: Pga3dPoint): Boolean = (1 until path.size).exists { i =>
    path(i - 1) == from && path(i) == to || path(i - 1) == to && path(i) == from
  }
}


object TownStreet {
  def apply(kind: StreetKind, path: Pga3dPoint*): TownStreet = TownStreet(kind, path.to(ArraySeq))
}
