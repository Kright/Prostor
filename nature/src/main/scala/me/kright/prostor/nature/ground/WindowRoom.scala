package me.kright.prostor.nature.ground

/** The part of a window that is whole on the card, in texels of the land. */
private[nature] final class WindowRoom {
  private var fromColumn, toColumn, fromRow, toRow = 0
  private var middleColumn, middleRow = 0
  private var isEmpty = true

  /** whether the window has its middle there, or near enough */
  def isAround(column: Double, row: Double): Boolean =
    !isEmpty && Math.abs(column - middleColumn) < WindowLevel.step && Math.abs(row - middleRow) < WindowLevel.step

  /** it is on its way there: what the two places have in common stays */
  def leave(column: Int, row: Int): Unit = {
    fromColumn = Math.max(fromColumn, column)
    toColumn = Math.min(toColumn, column + WindowLevel.side)
    fromRow = Math.max(fromRow, row)
    toRow = Math.min(toRow, row + WindowLevel.side)
  }

  /** it is there */
  def stand(column: Int, row: Int): Unit = {
    fromColumn = column
    toColumn = column + WindowLevel.side
    fromRow = row
    toRow = row + WindowLevel.side
    middleColumn = column + WindowLevel.side / 2
    middleRow = row + WindowLevel.side / 2
    isEmpty = false
  }

  /** texels from a place to the nearest one that is not there, below zero outside */
  def around(column: Double, row: Double): Double =
    if (fromColumn >= toColumn || fromRow >= toRow) -1
    else Math.min(Math.min(column - fromColumn, toColumn - 1 - column), Math.min(row - fromRow, toRow - 1 - row))
}
