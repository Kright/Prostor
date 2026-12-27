package me.kright.prostor.editor

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.remote.{RemoteServer, RemoteTool}

import scala.collection.immutable.ArraySeq

/** The way in for an agent, a `RemoteServer`, for as long as the owner has it open. Shut at first: nothing listens then.
 *
 * @param about for an agent that has just come
 * @param tools those of the editor, asked for at each opening */
private[editor] final class AgentDoor(app: ProstorApp, port: Int, about: String, tools: () => ArraySeq[RemoteTool], tell: String => Unit) extends AutoCloseable {
  private var server: RemoteServer | Null = null

  def isOpen: Boolean = server != null

  /** by which Claude Code is told of it, null while it is shut */
  def command: String | Null = {
    val opened = server
    if (opened == null) null else opened.command
  }

  /** It stays shut, and it is told why, if another program has the port. */
  def open(): Unit = if (!isOpen) {
    val opened = new RemoteServer(app, port, about)
    if (opened.address == null) {
      opened.close()
      tell(s"the door stays shut: the port $port is taken by another program. Another editor with an open door?")
    } else {
      tools().foreach(opened.add)
      server = opened
    }
  }

  /** once a turn, after the draw */
  def answer(): Unit = {
    val opened = server
    if (opened != null) opened.answer()
  }

  /** Who waits for an answer is told so, and the port is free. */
  override def close(): Unit = {
    val opened = server
    server = null
    if (opened != null) opened.close()
  }
}
