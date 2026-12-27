package me.kright.prostor.bench

import java.io.{BufferedReader, InputStreamReader, PrintStream}
import java.util.concurrent.TimeUnit
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** A [[PaceServer]] of some tree in a program of its own.
 *
 * @param launcher a script that starts the bench of that tree with the arguments it is given */
final class PaceClient(launcher: String, card: String) extends AutoCloseable {
  private val process = new ProcessBuilder(launcher, "serve", "--card", card).redirectError(ProcessBuilder.Redirect.INHERIT).start()
  private val out = new PrintStream(process.getOutputStream, true)
  private val in = new BufferedReader(new InputStreamReader(process.getInputStream))

  /** what a frame of the scene does; null if that tree has no such scene */
  def open(scene: String): FrameFacts | Null = {
    val lines = ask(s"open $scene")
    if (lines == ArraySeq("unknown")) null else FrameFacts.parse(lines)
  }

  def turn(): PaceTurn = PaceTurn(ask("turn").map(PaceRow.parse))

  override def close(): Unit = {
    out.close()
    if (!process.waitFor(20, TimeUnit.SECONDS)) process.destroyForcibly()
  }

  private def ask(question: String): ArraySeq[String] = {
    out.println(question)
    val lines = ArrayBuffer[String]()
    while (lines.isEmpty || lines.last != "done") {
      val line = in.readLine()
      if (line == null) throw new IllegalStateException(s"$launcher has ended when asked: $question")
      if (line.startsWith(PaceServer.mark)) lines += line.substring(PaceServer.mark.length)
    }
    ArraySeq.from(lines.init)
  }
}
