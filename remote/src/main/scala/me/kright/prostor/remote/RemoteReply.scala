package me.kright.prostor.remote

/** @param isError the question was not answered, and the text says why and what to do */
private[remote] final case class RemoteReply(answer: RemoteAnswer, isError: Boolean)


private[remote] object RemoteReply {
  def refusal(text: String): RemoteReply = RemoteReply(RemoteAnswer(text), isError = true)
}
