package me.kright.prostor.nature.scatter

import java.util.concurrent.atomic.AtomicReferenceArray

/** What stands near a place, for any thread and without a lock: a block is made by who asks first, and the last ones asked for are kept. Two threads may make the same one, alike.
 *
 * @param side of a block, metres */
private[nature] final class ScatterBlocks[T](val side: Double)(make: (Int, Int) => Array[T]) {
  import ScatterBlocks.kept

  private val blocks = new AtomicReferenceArray[ScatterBlock[T]](kept * kept)

  def of(metres: Double): Int = Math.floor(metres / side).toInt

  def at(column: Int, row: Int): Array[T] = {
    val place = Math.floorMod(row, kept) * kept + Math.floorMod(column, kept)
    val known: ScatterBlock[T] | Null = blocks.get(place)
    if (known != null && known.column == column && known.row == row) known.things
    else {
      val made = new ScatterBlock(column, row, make(column, row))
      blocks.set(place, made)
      made.things
    }
  }

  /** all of the blocks that a square around a place touches */
  inline def around(x: Double, z: Double, radius: Double)(inline take: T => Unit): Unit = {
    val toColumn = of(x + radius)
    val toRow = of(z + radius)
    var row = of(z - radius)
    while (row <= toRow) {
      var column = of(x - radius)
      while (column <= toColumn) {
        val things = at(column, row)
        var i = 0
        while (i < things.length) {
          take(things(i))
          i += 1
        }
        column += 1
      }
      row += 1
    }
  }
}


private[nature] object ScatterBlocks {
  /** blocks along x, and along z: 1024 of 52 m with ten plants each take some 1 MB */
  private inline val kept = 32
}
