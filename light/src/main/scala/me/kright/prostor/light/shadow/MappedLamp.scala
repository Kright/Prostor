package me.kright.prostor.light.shadow

import me.kright.prostor.vulkan.VulkanCommandList

/** What [[LampMaps]] knows of the lamp of a number, beside its place in `columns`. */
private[light] final class MappedLamp(val number: Int, columns: LampColumns) {
  /** the map that is read, and the one whose place it takes for a moment */
  var shown = new LampMap
  var before = new LampMap
  /** frames until `before` is gone; 0: it is not there */
  var fading = 0
  /** where the shaders find its map for the first of the precise boxes, -1 for none; and where the last list has found it */
  var rowOfBox = -1
  var rowOfBoxBefore = -1

  /** `shown` has something to show */
  var isDrawn = false
  /** all of `shown` is to be drawn, from where the lamp is now */
  var isAnew = true
  /** in the frame that is being planned */
  var isPlanned = false
  /** the list that draws the map and is not submitted yet */
  var drawnBy: VulkanCommandList | Null = null

  /** frames it has waited to be drawn */
  var late = 0
  /** the most commands that a face has needed, -1 if nobody has told */
  var commands = -1

  def metres: Double = columns.metres(number)

  def faces: Int = columns.faces(number)

  def wanted: Int = columns.wanted(number)

  def side: Int = columns.side(number)

  def except: Int = columns.except(number)

  def casts: Boolean = columns.mapScale(number) > 0

  /** of the light that is by `before` yet */
  def shareOfBefore: Double = fading / (LampTiles.framesToFade + 1.0)

  def isInPlace: Boolean = shown.side == side && shown.faces == faces

  def isWaiting: Boolean = side > 0 && (isAnew || !isInPlace || shown.isStale)

  /** what [[isWaiting]] is about */
  def texelsToDraw: Long = if (isAnew || !isInPlace) texelsAt(side) else shown.staleTexels

  def texelsAt(side: Int): Long = faces.toLong * side * side

  /** the longest waiting first of all that have nothing to show, then the largest and latest */
  def urgency: Long = (if (isDrawn) 0L else 1L << 42) + Math.min(side.toLong * (late + 1), (1L << 42) - 1)
}
