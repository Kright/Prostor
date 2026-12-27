package me.kright.prostor.bench

import java.nio.file.Files
import java.time.LocalDate
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** Lets two trees draw the same scenes by turns and tells what takes another time; with `--meshlets` one tree, scenes with meshlets and as they are. */
final class TimesCommand(options: BenchOptions, device: BenchDevice) {
  private val here = options("--here")
  private val other = options.get("--other")
  private val pairs = options.getOrElse("--pairs", "12").toInt
  private val isOfMeshlets = options.has("--meshlets")
  private val scenes = (if (isOfMeshlets) BenchScenes.withMeshlets(options.scenes) else BenchScenes.named(options.scenes)(_.isTimed)).filter(_.displays == 1 || !options.has("--one-display"))

  /** @return whether nothing takes another time */
  def run(): Boolean = {
    println(s"${device.name}, ${scenes.size} scenes${if (other == null) "" else ", GPU and CPU of the frame in ms, how they have changed, ± what could not be seen"}")
    val first = measure(scenes, isHereFirst = true)
    first.foreach(times => println(line(times)))
    if (isOfMeshlets) for (times <- first) println(s"${times.scene}: ${times.triangles} triangles are drawn, ${times.trianglesBefore} without meshlets")
    val unlike = if (isOfMeshlets) first.filterNot(_.hasOtherTriangles) else ArraySeq.empty[SceneTimes]

    val told = confirmed(first.map(times => (times.scene, times.seen)).filter(_._2.nonEmpty), starts = 2)

    println()
    for (times <- first; what <- times.others) println(s"${times.scene}: $what")
    if (other != null && told.isEmpty) println("nothing takes another time")
    for ((scene, changes) <- told) println((s"$scene:" +: changes.map(_.text)).mkString("\n    "))
    for (times <- unlike) println(s"${times.scene}: NOTHING IS LEFT OUT, its times say nothing of meshlets")
    write(first)
    told.isEmpty && unlike.isEmpty
  }

  /** What new programs see again as often as they are started, by the one that has seen least. */
  private def confirmed(suspected: ArraySeq[(BenchScene, ArraySeq[SeenChange])], starts: Int): ArraySeq[(BenchScene, ArraySeq[SeenChange])] = {
    if (suspected.isEmpty || starts == 0) return suspected
    println(s"once more by new programs: ${suspected.map(_._1).mkString(", ")}")
    val again = measure(suspected.map(_._1), isHereFirst = starts % 2 == 1)
    val left = suspected.zip(again).map { case ((scene, changes), times) => (scene, changes.flatMap(seenAgain(_, times.seen))) }
    confirmed(left.filter(_._2.nonEmpty), starts - 1)
  }

  private def seenAgain(change: SeenChange, again: ArraySeq[SeenChange]): Option[SeenChange] =
    again.find(now => now.what == change.what && now.change.isLike(change.change)).map(now => Seq(now, change).minBy(seen => Math.abs(seen.change.share)))

  /** @param isHereFirst that one is started first and opens each scene first, which gets it other memory: in the next run it has to be the other */
  private def measure(scenes: ArraySeq[BenchScene], isHereFirst: Boolean): ArraySeq[SceneTimes] = Using.Manager { use =>
    def start(launcher: String): PaceClient = use(new PaceClient(launcher, device.card))

    val clock = use(new GpuClock(device.name))
    val early = if (isHereFirst || other == null) null else start(other)
    val ofHere = start(here)
    val ofOther = if (early != null || other == null) early else start(other)
    scenes.map(measure(_, ofHere, ofOther, isHereFirst, clock))
  }.get

  private def measure(scene: BenchScene, ofHere: PaceClient, ofOther: PaceClient | Null, isHereFirst: Boolean, clock: GpuClock): SceneTimes = {
    var factsOfOther: FrameFacts | Null = null

    def openOther(): Boolean = {
      if (ofOther != null) factsOfOther = ofOther.open(if (isOfMeshlets) BenchScenes.withoutMeshlets(scene).name else scene.name)
      factsOfOther != null
    }

    val isOpenEarly = !isHereFirst && openOther()
    val facts = ofHere.open(scene.name)
    if (facts == null) throw new IllegalStateException(s"$here has no scene $scene")
    // null too for a scene that is new
    val compared = if (isOpenEarly || isHereFirst && openOther()) ofOther else null
    val (after, before) = (ArrayBuffer[PaceTurn](), ArrayBuffer[PaceTurn]())
    clock.mhz()
    for (i <- 0 until pairs) {
      // here there, there here: what drifts is alike for both
      if (i % 2 == 0) after += ofHere.turn()
      if (compared != null) before += compared.turn()
      if (i % 2 == 1) after += ofHere.turn()
    }
    new SceneTimes(scene, facts, ArraySeq.from(after), ArraySeq.from(before), clock.mhz(), factsOfOther)
  }

  private def line(times: SceneTimes): String = {
    def changed(change: TimeChange | Null): String =
      if (change == null) "" else f"${100 * change.share}%+6.1f %% ±${100 * change.blur}%-5.1f"

    f"${times.scene.name}%-20s ${times.mhz}%5.0f MHz  GPU ${times.ms(_.gpuNs)}%7.3f ${changed(times.gpu(PaceRow.frame))}  CPU ${times.ms(_.cpuNs)}%7.3f ${changed(times.cpu(PaceRow.frame))}"
  }

  /** `times.txt` with all passes and `journal.tsv` with a line for a scene, below the names of its columns */
  private def write(all: ArraySeq[SceneTimes]): Unit = {
    Files.createDirectories(options.folder)
    val lines = all.flatMap { times =>
      line(times) +: times.paths.tail.map { path =>
        val change = times.gpu(path)
        f"    $path%-40s ${times.ms(_.gpuNs, path)}%7.3f${if (change == null) "" else f" ${100 * change.share}%+6.1f %% ±${100 * change.blur}%.1f"}"
      }
    }
    Files.write(options.folder.resolve("times.txt"), (device.name +: lines).asJava)
    val journal = all.map(times => JournalLine.of(LocalDate.now(), options.get("--commit"), device.name, times).text)
    Files.write(options.folder.resolve("journal.tsv"), (JournalLine.header +: journal).asJava)
  }
}
