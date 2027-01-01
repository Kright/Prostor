package me.kright.prostor.region

/** Numbers of a large grid with memory only for the blocks where one was set; elsewhere they are 0. Threads may write side by side, each into blocks of its own. */
private[region] final class SparseGrid(blocks: GridBlocks) {
  private val values = new Array[Array[Double] | Null](blocks.count)

  def apply(row: Int, column: Int): Double = {
    val block = values(blocks.of(row, column))
    if (block == null) 0 else block(GridBlocks.within(row, column))
  }

  def update(row: Int, column: Int, value: Double): Unit = {
    val number = blocks.of(row, column)
    val known = values(number)
    val block = if (known != null) known else new Array[Double](GridBlocks.side * GridBlocks.side)
    if (known == null) values(number) = block
    block(GridBlocks.within(row, column)) = value
  }
}


/** A large grid in blocks of [[GridBlocks.side]] rows and columns, which are made side by side. */
private[region] final class GridBlocks(val whole: GridPart) {
  private val down = (whole.rows + GridBlocks.side - 1) / GridBlocks.side
  private val across = (whole.columns + GridBlocks.side - 1) / GridBlocks.side

  def count: Int = down * across

  def of(row: Int, column: Int): Int = row / GridBlocks.side * across + column / GridBlocks.side

  def apply(number: Int): GridPart = {
    val (row, column) = (number / across * GridBlocks.side, number % across * GridBlocks.side)
    GridPart(row, column, Math.min(GridBlocks.side, whole.rows - row), Math.min(GridBlocks.side, whole.columns - column))
  }

  def touching(part: GridPart): Iterator[Int] =
    for (row <- (part.firstRow / GridBlocks.side to (part.endRow - 1) / GridBlocks.side).iterator; column <- part.firstColumn / GridBlocks.side to (part.endColumn - 1) / GridBlocks.side) yield row * across + column

  /** @param work called by several threads, once for each number */
  def sideBySide(numbers: Iterator[Int])(work: Int => Unit): Unit = java.util.Arrays.stream(numbers.toArray).nn.parallel().nn.forEach(number => work(number))
}


private[region] object GridBlocks {
  /** points along a side: 4 km of a large place, and what is made around a block for its sake is less than the block */
  val side = 200

  def within(row: Int, column: Int): Int = row % side * side + column % side
}
