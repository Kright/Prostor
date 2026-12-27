package me.kright.prostor.remote

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.engine.ProstorApp

import java.net.BindException
import scala.collection.immutable.ArraySeq
import scala.io.Source
import scala.util.Using

/** Lets an agent ask a running program what it draws and why, by the Model Context Protocol. There is no door until a program makes one; it is open to any
 * program of this machine, until it is closed: then the port is free, and another server may be made. Where the port is taken the program is told so and goes on without a door.
 *
 * @param port    the same for all programs, so that a client is told of it once; 0 for any that is free, [[address]] tells which
 * @param about   of the program, for who has not seen it: what is to be seen, what its nodes are called
 * @param beginS  seconds until the loop has to take a question up: who asks is told then that it did not
 * @param answerS seconds that an answer may take after that */
final class RemoteServer(app: ProstorApp, port: Int = RemoteServer.usualPort, about: String = "", beginS: Double = 10, answerS: Double = 30) extends AutoCloseable {
  private val scope = new CloseableScope
  @volatile private var known: ArraySeq[RemoteTool] = EngineTools.of(app)
  private val questions = new RemoteQuestions(Thread.currentThread, beginS, answerS)
  private val protocol = new McpProtocol(app.title, RemoteServer.instructions(app.title, about), () => known, questions.ask)
  private val door: RemoteDoor | Null = try scope(new RemoteDoor(port, protocol.reply)) catch {
    case e: BindException =>
      app.tell(s"${app.title} goes on without a door for agents: the port $port is taken (${e.getMessage}), by another program with its door open? `new RemoteServer(app, port = …)` takes another")
      null
  }
  // before the door: those who wait are told, not cut off
  scope(questions)
  if (command != null) app.tell(s"${app.title}: its door is open to any program of this machine. Once for all starts: $command")

  /** null without a door */
  def address: String | Null = if (door == null) null else s"http://127.0.0.1:${door.address.getPort}${RemoteDoor.path}"

  /** what Claude Code is told of it by, once for all starts; null without a door */
  def command: String | Null = if (address == null) null else s"claude mcp add --scope user --transport http prostor $address"

  /** of the engine, then those of the program */
  def tools: ArraySeq[RemoteTool] = known

  /** a question of the program's own */
  def add(tool: RemoteTool): Unit = {
    if (known.exists(_.name == tool.name)) throw new IllegalArgumentException(s"there is a tool \"${tool.name}\" already")
    known :+= tool
  }

  /** Once a turn of the loop, after `app.draw`: answers one question, or a part of it. Without one it costs nothing in a window. A run without one, which nothing else holds back,
   * would be over before the first.
   *
   * @param waitS seconds to stand still for the next question if there is none */
  def answer(waitS: Double = if (app.headless == null) 0 else 0.1): Unit = if (door != null) questions.turn((waitS * 1e9).toLong)

  /** Who waits for an answer is told that there will be none. */
  override def close(): Unit = scope.close()
}


object RemoteServer {
  inline val usualPort = 21767

  private def instructions(title: String, about: String): String = {
    s"The running program \"$title\"${if (about.isEmpty) "" else s": $about"}.\n${resource("instructions.txt")}"
  }

  private[remote] def resource(name: String): String =
    Using.resource(Source.fromInputStream(getClass.getResourceAsStream(name).nn, "UTF-8"))(_.mkString)
}
