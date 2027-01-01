package me.kright.prostor.region

import scala.collection.immutable.ArraySeq

/** On which side of the street they drive, by boxes around the lands where it is the left one: coarse at borders. */
object DrivingSide {
  import GeoBox.ofLand

  private val left = ArraySeq(
    ofLand(49.8, 61.0, -11.0, 1.9), ofLand(30.0, 46.0, 129.0, 146.0), ofLand(5.5, 34.0, 68.0, 90.0), ofLand(-48.0, -9.5, 112.0, 179.0), ofLand(-11.0, 7.0, 95.0, 141.0),
    ofLand(5.6, 20.5, 97.3, 105.6), ofLand(-35.0, 5.0, 16.5, 42.0), ofLand(34.5, 35.8, 32.2, 34.6), ofLand(35.7, 36.1, 14.1, 14.6), ofLand(22.1, 22.6, 113.8, 114.5))

  /** @param place null for one that is nowhere: they drive on the right */
  def isLeftAt(place: GeoPoint | Null): Boolean = place != null && left.exists(_.contains(place))
}
