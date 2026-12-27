package me.kright.prostor.inspector

/** the name of an open group over its columns; places are in heights of a letter */
private[inspector] final class FrameGraphBand(val scope: FrameGraphScope, val firstColumn: Int) {
  var lastColumn = firstColumn
  var x, y, width = 0f
}
