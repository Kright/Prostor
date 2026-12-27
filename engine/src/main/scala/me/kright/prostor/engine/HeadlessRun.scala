package me.kright.prostor.engine

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** A run without a window: so many frames, all of one length, and what it leaves behind. Two of them are the same bit for bit.
 *
 * @param dt     seconds
 * @param png    the folder for pictures of frames, or a file `….png` for the last one alone; null for none
 * @param every  which of the frames go into the folder, the last one always
 * @param pixels of the last frame, whose light and place are told
 * @param report whether the times of the last frame are told, and the counts of the scene
 * @param explain paths of nodes of the scene, for each of which it is told after the last frame why it is seen or not: [[ProstorApp.explain]]
 * @param script what the user does: called before the program sees the input, with the number of the frame, from 1
 * @param tell   takes the lines about pixels, nodes and times
 * @param draws  whether the frame of this number is drawn. One that is not has all but a picture: input, panels, loading, and questions to the scene, as `pick`, by its viewpoint; its pixels and files
 *               are refused. For a test on a slow card that asks what the program does and not how it looks
 * @param isOverThree the picture is that of a window over three monitors: three times as wide as the program asks for
 * @param loadsAtOnce models are there when `load` returns; without it they come when they are read, and two runs may differ */
final class HeadlessRun(val frames: Int,
                        val dt: Double = 1.0 / 60,
                        png: Path | Null = null,
                        every: Int = 1,
                        pixels: ArraySeq[(Int, Int)] = ArraySeq.empty,
                        report: Boolean = false,
                        explain: ArraySeq[String] = ArraySeq.empty,
                        script: (Long, FrameInput) => Unit = (_, _) => (),
                        tell: String => Unit = println(_),
                        private[engine] val draws: Long => Boolean = _ => true,
                        val loadsAtOnce: Boolean = true,
                        val isOverThree: Boolean = false) {
  require(frames > 0 && dt > 0 && every > 0, s"a run of $frames frames of $dt s, a picture of every $every")

  private[engine] def beforeFrame(number: Long, input: FrameInput): Unit = {
    input.begin()
    script(number, input)
  }

  private[engine] def afterFrame(app: ProstorApp): Unit = {
    val number = app.frameNumber
    val isLast = number == frames
    for (i <- app.windows.indices) {
      val file = pictureOf(number, isLast, window = i)
      if (file != null) app.savePng(file, window = i)
    }
    if (isLast) {
      for ((x, y) <- pixels) tell(s"pixel $x, $y: ${app.pixel(x, y)}")
      for (path <- explain) tell(explanationOf(app, path))
      if (report) {
        tell(app.report)
        if (app.isSceneDrawn) tell(app.counts.toString)
      }
    }
  }

  private def explanationOf(app: ProstorApp, path: String): String = {
    if (!app.isSceneDrawn) s"$path: the program has drawn no scene"
    else try app.explain(app.scene.node(path)).toString catch {
      case e: NoSuchElementException => s"$path: ${e.getMessage}"
    }
  }

  /** null if there is to be none */
  private def pictureOf(number: Long, isLast: Boolean, window: Int): Path | Null = {
    if (png == null) null
    else if (png.toString.endsWith(".png")) {
      if (!isLast) null
      else if (window == 0) png
      else png.resolveSibling(s"${png.getFileName.toString.stripSuffix(".png")}-$window.png")
    }
    else if (isLast || number % every == 0) png.resolve(HeadlessRun.pictureName(number, window))
    else null
  }
}


object HeadlessRun {
  private val usage = "--headless <frames> [--dt <seconds>] [--png <folder or file.png>] [--every <frames>] [--pixel <x>,<y>]... [--explain <node>]... [--report] [--three]"
  private val valued = ArraySeq("--headless", "--dt", "--png", "--every", "--pixel", "--explain")

  /** By the options of a command line; null if there are none: a run with a window. Those of the program itself are refused: [[split]]. */
  def of(options: Seq[String]): HeadlessRun | Null = {
    val (run, own) = split(options)
    if (own.nonEmpty) refuse(s"${own.head} is unknown")
    run
  }

  /** The same for a program with options of its own: those are given back in their order, wherever they stood.
   *
   * @param script what the user does, if the run is without a window */
  def split(options: Seq[String], script: (Long, FrameInput) => Unit = (_, _) => ()): (HeadlessRun | Null, ArraySeq[String]) = {
    val values = mutable.LinkedHashMap[String, String]()
    val pixels = ArraySeq.newBuilder[(Int, Int)]
    val explain = ArraySeq.newBuilder[String]
    val own = ArraySeq.newBuilder[String]
    var left = options.toList

    def read[T](option: String, text: String)(parse: String => Option[T]): T =
      parse(text).getOrElse(refuse(s"$option $text"))

    while (left.nonEmpty) {
      val option = left.head
      left = left.tail
      if (option == "--report" || option == "--three") values(option) = ""
      else if (!valued.contains(option)) own += option
      else {
        val value = left.headOption.getOrElse(refuse(s"$option has no value"))
        left = left.tail
        values(option) = value
        if (option == "--explain") explain += value
        if (option == "--pixel") pixels += read(option, value)(text => text.split(',').map(_.toIntOption) match {
          case Array(Some(x), Some(y)) => Some((x, y))
          case _ => None
        })
      }
    }

    if (values.isEmpty) return (null, own.result())

    val frames = values.getOrElse("--headless", refuse(s"${values.head(0)} without --headless"))
    val run = new HeadlessRun(
      frames = read("--headless", frames)(_.toIntOption),
      dt = values.get("--dt").fold(1.0 / 60)(read("--dt", _)(_.toDoubleOption)),
      png = values.get("--png").fold[Path | Null](null)(Path.of(_)),
      every = values.get("--every").fold(1)(read("--every", _)(_.toIntOption)),
      pixels = pixels.result(),
      report = values.contains("--report"),
      explain = explain.result(),
      script = script,
      isOverThree = values.contains("--three"))
    (run, own.result())
  }

  private def refuse(what: String): Nothing = throw new IllegalArgumentException(s"$what; a run without a window: $usage")

  /** `frame-0020.png`, and `frame-0020-1.png` of the second window */
  def pictureName(frame: Long, window: Int = 0): String = {
    val number = frame.toString.reverse.padTo(4, '0').reverse
    if (window == 0) s"frame-$number.png" else s"frame-$number-$window.png"
  }
}
