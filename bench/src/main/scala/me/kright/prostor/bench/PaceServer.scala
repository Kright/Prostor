package me.kright.prostor.bench

import java.io.BufferedReader
import scala.util.Using

/** Draws what another program asks for, a line for a question, so that two trees can take turns. Lines of its answers begin with
 * [[PaceServer.mark]], and the last of an answer is `done`. */
final class PaceServer(device: BenchDevice, in: BufferedReader) {
  def serve(): Unit = Using.resource(new BenchModels) { models =>
    var run: BenchRun | Null = null
    try {
      var line = in.readLine()
      while (line != null) {
        line.split(" ") match {
          case Array("open", name) =>
            if (run != null) run.close()
            run = null
            val scene = BenchScenes.all.find(_.name == name)
            if (scene.isEmpty) say("unknown")
            else {
              val opened = new BenchRun(scene.get, models, device.card)
              run = opened
              opened.draw(PaceServer.warmUp)
              opened.facts.lines.foreach((name, value) => say(s"$name\t$value"))
            }
          case Array("turn") => turn(run.nn).rows.foreach(row => say(row.line))
          case _ => throw new IllegalArgumentException(s"the bench is asked: $line")
        }
        say("done")
        line = in.readLine()
      }
    } finally if (run != null) run.close()
  }

  private def turn(run: BenchRun): PaceTurn = {
    run.draw(PaceServer.skipped + PaceServer.measured)
    run.finish()
    val history = run.app.frames.history
    PaceTurn.of((history.length - PaceServer.measured until history.length).map(history(_)))
  }

  private def say(line: String): Unit = println(PaceServer.mark + line)
}


object PaceServer {
  val mark: String = "bench: "

  /** the compiler of the JVM needs them */
  private inline val warmUp = 400

  /** those after the turn of the other program: caches and the clock */
  private inline val skipped = 12
  private inline val measured = 60
}
