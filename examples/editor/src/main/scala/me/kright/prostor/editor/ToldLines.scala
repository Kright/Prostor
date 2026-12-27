package me.kright.prostor.editor

import me.kright.prostor.scenefile.{LayoutLine, LayoutSky}

import scala.collection.mutable

/** The lines of the scene as an agent has been told them. One that is another by now is not written over: what the owner has done to it since would be lost. */
private[editor] final class ToldLines {
  private val told = mutable.HashMap[String, String]()

  /** @return its text */
  def tell(line: LayoutLine): String = {
    told(ToldLines.keyOf(line)) = line.line
    line.line
  }

  def isTold(line: LayoutLine): Boolean = told.get(ToldLines.keyOf(line)).contains(line.line)
}


private object ToldLines {
  private def keyOf(line: LayoutLine): String = line match {
    case _: LayoutSky => "the sky"
    case other => other.toString
  }
}
