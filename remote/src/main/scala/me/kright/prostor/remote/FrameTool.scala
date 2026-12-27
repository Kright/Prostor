package me.kright.prostor.remote

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.inspector.{FrameGraph, ObservedFrame}

/** `app.report` and the graph of a frame */
private[remote] object FrameTool {
  def apply(app: ProstorApp): RemoteTool = RemoteTool("frame",
    "Where the time of a frame goes and what its passes do: milliseconds of each pass on the GPU and the CPU, then the graph: which images and buffers each pass reads and leaves, and the largest of them. " +
      "Ask it when frames are slow (the larger of GPU and CPU bounds them, not the sum), when a pass is thought to be missing, or for the names of images for `image`. One frame, so ask twice.")(_ => new FrameAnswering(app))
}


private final class FrameAnswering(app: ProstorApp) extends RemoteAnswering {
  import app.given

  private val asked = new ObservedFrame(app.frames.history)

  override def poll(): RemoteAnswer | Null = {
    val frame = asked.ready
    if (frame == null) null
    else RemoteAnswer(s"${app.width} x ${app.height} pixels, frame ${app.frameNumber}, ${NodeText.number(1000 * app.dt)} ms from one to the next\n${app.reportOf(frame).linesIterator.next()}\n${FrameGraph.of(frame).text}")
  }

  override def close(): Unit = asked.close()
}
