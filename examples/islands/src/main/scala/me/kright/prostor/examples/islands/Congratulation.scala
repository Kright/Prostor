package me.kright.prostor.examples.islands

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.view.LineColor

/** Words for some seconds after the last ring, by the time of who looks: a pause does not hold them. */
final class Congratulation(app: ProstorApp, race: Race) {
  private var left = 0.0
  private var hasWon = false

  def isShown: Boolean = left > 0

  /** once a frame, between `nextFrame` and `draw` */
  def draw(): Unit = {
    left = if (!race.isWon) 0 else if (!hasWon) Congratulation.seconds else left - app.dt
    hasWon = race.isWon
    if (isShown) {
      app.text.line("Congratulations", y = 0.2, size = 0.08, color = LineColor(1, 0.80, 0.42))
      app.text.line(s"all rings in ${race.clock}", y = 0.27, size = 0.035)
    }
  }
}


private object Congratulation {
  private inline val seconds = 4.0
}
