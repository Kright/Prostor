package me.kright.prostor.engine

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*

class CollectorAdviceSuite extends AnyFunSuite {
  test("who has named no collector is told of ZGC, who has named any is left alone") {
    assert(CollectorAdvice.of(Seq("-Xmx4g", "--enable-native-access=ALL-UNNAMED", "-XX:-UseZGC")).nn.contains("-XX:+UseZGC"))
    for (name <- Seq("Z", "G1", "Parallel", "Serial", "Shenandoah")) assert(CollectorAdvice.of(Seq("-Xmx4g", s"-XX:+Use${name}GC")) == null)
  }

  test("the programs of this repository are started with the options that its README gives to a game") {
    val options = Files.readAllLines(Path.of("../tools/program.jvm")).asScala
    val readme = Files.readString(Path.of("../README.md"))
    assert(CollectorAdvice.of(options) == null)
    options.foreach(option => assert(readme.contains(s"\"$option\"") && readme.contains(s" $option "), option))
  }
}
