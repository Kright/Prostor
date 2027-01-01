package me.kright.prostor.region.surface

import java.util.concurrent.FutureTask

/** A [[KnownCell]] that is being made, by whoever runs it first, or is there. */
private[region] final class CellReading(make: () => KnownCell) extends Runnable {
  /** when it was asked for, by the clock of [[KnownCells]] */
  var asked = 0
  /** null until it is there */
  @volatile var cell: KnownCell | Null = null
  private val task = new FutureTask[KnownCell](() => {
    val made = make()
    cell = made
    made
  })

  /** also if it has failed */
  def isDone: Boolean = task.isDone

  override def run(): Unit = task.run()

  /** makes it, or waits for who does
   *
   * @throws java.util.concurrent.ExecutionException if it cannot be made */
  def await(): Unit = {
    task.run()
    task.get()
  }
}
