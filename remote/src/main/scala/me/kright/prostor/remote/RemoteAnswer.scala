package me.kright.prostor.remote

import scala.collection.immutable.ArraySeq

/** What a [[RemoteTool]] tells: that is its [[RemoteContent]], there already or made beside the loop. */
final class RemoteAnswer private(make: () => RemoteContent) extends RemoteAnswering {
  override def poll(): RemoteAnswer = this

  /** on the thread of who asks */
  private[remote] def content: RemoteContent = make()
}


object RemoteAnswer {
  def apply(text: String, pictures: ArraySeq[RemotePicture] = ArraySeq.empty): RemoteAnswer = {
    val content = RemoteContent(text, pictures)
    new RemoteAnswer(() => content)
  }

  /** For what takes longer than a part of a frame: `make` is called on another thread than that of the loop, once, and touches nothing that the program changes. */
  def beside(make: => RemoteContent): RemoteAnswer = new RemoteAnswer(() => make)
}
