package me.kright.prostor.bench

import java.nio.file.{Files, Path}
import java.util.concurrent.atomic.AtomicBoolean
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** Looks at the clock of the GPU while something is measured. */
final class GpuClock(deviceName: String) extends AutoCloseable {
  private val isOver = new AtomicBoolean(false)
  private val seen = ArrayBuffer[Double]()
  private val watcher = Thread.ofVirtual().start { () =>
    while (!isOver.get()) {
      val now = GpuClock.now(deviceName)
      if (now > 0) seen.synchronized(seen += now)
      Thread.sleep(200)
    }
  }

  /** the median since the call before, or what is now if that was too short; 0 if nobody tells */
  def mhz(): Double = seen.synchronized {
    val of = if (seen.isEmpty) GpuClock.now(deviceName) else TimeChange.median(ArraySeq.from(seen))
    seen.clear()
    of
  }

  override def close(): Unit = {
    isOver.set(true)
    watcher.join()
  }
}


private object GpuClock {
  /** MHz */
  def now(deviceName: String): Double = {
    if (deviceName.contains("NVIDIA")) {
      val process = new ProcessBuilder("nvidia-smi", "--query-gpu=clocks.gr", "--format=csv,noheader,nounits").start()
      new String(process.getInputStream.readAllBytes()).linesIterator.nextOption().flatMap(_.trim.toDoubleOption).getOrElse(0)
    } else if (amd == null) 0
    else Files.readString(amd).trim.toDouble / 1e6
  }

  private lazy val amd: Path | Null = {
    val cards = Path.of("/sys/class/drm")
    if (!Files.isDirectory(cards)) null
    else (for {
      card <- listed(cards) if card.getFileName.toString.matches("card[0-9]+")
      hwmon <- listed(card.resolve("device/hwmon"))
      file = hwmon.resolve("freq1_input") if Files.isReadable(file)
    } yield file).headOption.orNull
  }

  private def listed(folder: Path): Array[Path] = if (Files.isDirectory(folder)) Using.resource(Files.list(folder))(_.iterator.asScala.toArray) else Array.empty
}
