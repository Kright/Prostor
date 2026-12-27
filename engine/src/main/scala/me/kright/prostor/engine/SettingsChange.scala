package me.kright.prostor.engine

import me.kright.prostor.tone.{CanvasImages, DisplayCanvas}
import me.kright.prostor.loading.WorkBeside
import me.kright.prostor.scene.LodByError
import me.kright.prostor.vulkan.VulkanSignal

import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq

/** Takes a canvas and its scene from one set of settings to another: what is dear is made by an executor, and [[update]] takes it between two
 * frames, all at once. A window that comes to a display of another signal is such a change too. All is called on the thread of the frames.
 *
 * @param windows  those of the canvas
 * @param isReady  whether the scene can be drawn by them as it is
 * @param make     what a picture of these settings needs, and each window for its signal, on any thread
 * @param lods     null where the program has a rule of its own
 * @param isAtOnce the next [[update]] makes and takes it, so two runs are the same */
private[engine] final class SettingsChange(start: AppSettings, limits: AppLimits, canvas: DisplayCanvas, windows: () => ArraySeq[AppWindow],
                                           isReady: AppSettings => Boolean, make: (AppSettings, ArraySeq[VulkanSignal]) => CanvasImages, lods: LodByError | Null,
                                           executor: Executor, isAtOnce: Boolean) extends AutoCloseable {
  private var drawn = start
  private var last = start
  private val work = new WorkBeside[CanvasImages](executor, isAtOnce)
  private var ofWork = start
  private var signalsOfWork = ArraySeq.empty[VulkanSignal]
  private var whyNot: Throwable | Null = null

  /** those that frames are drawn by */
  def current: AppSettings = drawn

  /** the last that were asked for */
  def asked: AppSettings = last

  def failure: Throwable | Null = whyNot

  def ask(settings: AppSettings): Unit = {
    limits.require(settings)
    last = settings
    whyNot = null
  }

  /** whether something is being made for it */
  def isMaking: Boolean = work.isGoingOn

  /** Once a frame, before the windows take their images. After a [[failure]] nothing is made until something is asked for. */
  def update(mayBegin: Boolean): Unit = {
    takeMade()
    if (!isMaking) {
      if (last.isSamePicture(drawn) && isSentBy(last) && isReady(last)) {
        if (last != drawn) draw()
      } else if (mayBegin && whyNot == null) {
        val (settings, signals) = (last, signalsBy(last))
        ofWork = settings
        signalsOfWork = signals
        work.begin(() => make(settings, signals))
        takeMade()
      }
    }
  }

  override def close(): Unit = work.close()

  private def takeMade(): Unit = {
    val made = work.take()
    if (made != null) end(made)
  }

  private def end(result: CanvasImages | Throwable): Unit = result match {
    case images: CanvasImages =>
      if (!isWanted) images.close()
      else {
        try {
          canvas.take(images, windows().map(_.screenBy(last)))
          windows().foreach(_.goOver(last))
          draw()
        } catch { case e: Exception => fail(e) }
      }
    case why: Throwable => if (isWanted) fail(why)
  }

  /** whether what was begun is for what is asked for now */
  private def isWanted: Boolean = ofWork.isSamePicture(last) && signalsOfWork == signalsBy(last)

  private def signalsBy(settings: AppSettings): ArraySeq[VulkanSignal] = windows().map(_.signalBy(settings))

  private def isSentBy(settings: AppSettings): Boolean = {
    val windows = this.windows()
    var i = 0
    while (i < windows.length && windows(i).isSentBy(settings)) i += 1
    i == windows.length
  }

  private def draw(): Unit = {
    drawn = last
    if (lods != null) {
      lods.pixels = drawn.lodPixels
      lods.band = drawn.lodBand
    }
  }

  private def fail(why: Throwable): Unit = {
    last = drawn
    whyNot = why
  }
}
