package me.kright.prostor.remote

import scala.collection.immutable.ArraySeq

/** A question that a program answers to one outside of it. It knows nothing of how the question comes.
 *
 * No tool runs code that it is given, and none takes a path of a file: whoever asks may do no more than the tools do.
 *
 * @param name    of latin letters, digits, `_`, `-` and `.`
 * @param about   when to ask it, what it answers and what it cannot; it is all that who asks knows of it
 * @param changes whether the program is another one after it
 * @param answer  on the thread of the loop, between two frames. A [[RemoteAnswer]] at once, or one that comes later. What is thrown is told to who asks, and the program goes on. */
final class RemoteTool(val name: String, val about: String, val parameters: ArraySeq[RemoteParameter[?]] = ArraySeq.empty, val changes: Boolean = false)
                      (val answer: RemoteArguments => RemoteAnswering) {
  require(name.matches("[A-Za-z0-9_.-]{1,64}"), s"a tool \"$name\": its name has 1 to 64 latin letters, digits, _, - and .")
  require(parameters.map(_.name).distinct.length == parameters.length, s"the tool $name has two parameters of one name")

  private[remote] def argumentsOf(values: Json): RemoteArguments = new RemoteArguments(name, parameters, values)
}
