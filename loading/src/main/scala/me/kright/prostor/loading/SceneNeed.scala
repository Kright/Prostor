package me.kright.prostor.loading

import me.kright.prostor.scene.{GeometrySize, SceneLimits}

/** What things take of [[SceneLimits]], in each of its numbers; of many of a kind, by their mean. */
private[loading] final case class SceneNeed(vertices: Double, words: Double, versions: Double, imageBytes: Double, objects: Double, materials: Double) {
  def +(other: SceneNeed): SceneNeed =
    SceneNeed(vertices + other.vertices, words + other.words, versions + other.versions, imageBytes + other.imageBytes, objects + other.objects, materials + other.materials)

  def *(times: Double): SceneNeed = SceneNeed(vertices * times, words * times, versions * times, imageBytes * times, objects * times, materials * times)

  def -(other: SceneNeed): SceneNeed = this + other * -1

  /** 1 when that of the limits which is the nearest to its end has no more room than a [[WorldPlanner]] would give it */
  def shareOf(limits: SceneLimits): Double = {
    val room = limits.geometry
    val geometry = Math.max(vertices / room.vertices, Math.max(words / room.words, versions / room.versions)) / SceneNeed.mostGeometry
    val images = imageBytes / limits.imageBytes / SceneNeed.mostImages
    Math.max(Math.max(geometry, images), Math.max(objects / limits.objects, materials / limits.materials) / SceneNeed.mostCounts)
  }
}


private[loading] object SceneNeed {
  // under what a planner fills, or it would make all coarser first
  private inline val mostGeometry = 0.8
  private inline val mostImages = 0.85
  private inline val mostCounts = 0.95

  val zero: SceneNeed = SceneNeed(0, 0, 0, 0, 0, 0)

  def apply(geometry: GeometrySize, imageBytes: Long, objects: Long, materials: Long): SceneNeed =
    SceneNeed(geometry.vertices.toDouble, geometry.words.toDouble, geometry.versions.toDouble, imageBytes.toDouble, objects.toDouble, materials.toDouble)
}
