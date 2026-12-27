package me.kright.prostor.engine

import java.lang.management.ManagementFactory
import scala.jdk.CollectionConverters.*

/** Java chooses its collector of garbage before the first line of a program runs, so the engine can only say which one frames want. */
private[engine] object CollectorAdvice {
  private val collector = """-XX:\+Use\w+GC""".r

  /** On a thread of its own: Java takes 50 ms on a Steam Deck to say what it was started with. */
  def tellBeside(title: String, tell: String => Unit): Unit = {
    val _ = Thread.ofPlatform().daemon().name(s"$title/collector").start { () =>
      val advice = of(ManagementFactory.getRuntimeMXBean.getInputArguments.asScala)
      if (advice != null) tell(s"$title: $advice")
    }
  }

  /** @param options of Java, those the program was started with
   * @return null if one of them names a collector, whichever it is: by itself Java never takes one with short pauses */
  def of(options: Iterable[String]): String | Null = {
    if (options.exists(collector.matches)) null
    else "Java collects garbage as it likes, and a frame may wait 5 to 75 ms for it: start it with -XX:+UseZGC, whose pauses are shorter than 0.1 ms. " +
      "The whole line of options is in the README.md of the engine. Who names any other, -XX:+UseG1GC for one, is not told this"
  }
}
