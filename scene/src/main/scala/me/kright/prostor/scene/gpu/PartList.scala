package me.kright.prostor.scene.gpu

import me.kright.prostor.scene.{ScenePart, given}

/** Parts of a scene in the order in which they have come. One goes without a look at the others: its place stays empty until half of the places are. */
private[scene] final class PartList {
  private var parts = new Array[ScenePart | Null](16)
  private var end = 0
  private var holes = 0

  /** those that [[apply]] is asked for */
  def placeCount: Int = end

  /** null for an empty place */
  def apply(place: Int): ScenePart | Null = parts(place)

  def add(part: ScenePart): Unit = {
    if (end == parts.length) parts = java.util.Arrays.copyOf(parts, 2 * end).nn
    parts(end) = part
    part.placeInList = end
    end += 1
  }

  def remove(part: ScenePart): Unit = {
    parts(part.placeInList) = null
    holes += 1
    if (2 * holes > end) close()
  }

  private def close(): Unit = {
    val before = end
    end = 0
    holes = 0
    var place = 0
    while (place < before) {
      val part = parts(place)
      parts(place) = null
      if (part != null) add(part)
      place += 1
    }
  }
}
