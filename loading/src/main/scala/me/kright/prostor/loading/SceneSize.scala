package me.kright.prostor.loading

import me.kright.prostor.scene.GeometrySize

/** What models take of the [[me.kright.prostor.scene.SceneLimits]] of a scene. */
final case class SceneSize(geometry: GeometrySize, imageBytes: Long) derives CanEqual {
  def bytes: Long = geometry.bytes + imageBytes

  def +(other: SceneSize): SceneSize = SceneSize(geometry + other.geometry, imageBytes + other.imageBytes)

  def -(other: SceneSize): SceneSize = SceneSize(geometry - other.geometry, imageBytes - other.imageBytes)

  /** in each of its numbers */
  def isWithin(room: SceneSize): Boolean = geometry.isWithin(room.geometry) && imageBytes <= room.imageBytes
}

object SceneSize {
  val zero: SceneSize = SceneSize(GeometrySize.zero, imageBytes = 0)
}
