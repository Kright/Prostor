package me.kright.prostor.loading

import me.kright.prostor.scene.GeometrySize

import scala.collection.mutable

/** What many models take together: an image that several have counts once. */
private[loading] final class WorldSum {
  private val images = mutable.HashSet[StreamedImage]()
  private var vertices, words, versions = 0L
  private var imageBytes = 0L
  var materials = 0L
  /** counted by who knows how often a model stands */
  var objects = 0L

  def clear(): Unit = {
    images.clear()
    vertices = 0
    words = 0
    versions = 0
    imageBytes = 0
    materials = 0
    objects = 0
  }

  def add(size: StreamedSize): Unit = {
    vertices += size.geometry.vertices
    words += size.geometry.words
    versions += size.geometry.versions
    materials += size.materials
    size.images.foreach(image => if (images.add(image)) imageBytes += image.bytes)
  }

  def size: SceneSize = SceneSize(GeometrySize(vertices, words, versions), imageBytes)
}
