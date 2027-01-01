package me.kright.prostor.osm

import me.kright.prostor.osm.source.SideBySide

import java.lang.management.{ManagementFactory, MemoryType}
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.jdk.StreamConverters.*
import scala.util.Using

/** What a place costs to open for the first time if the cache has no cells of it, and again: `osm/Test/runMain me.kright.prostor.osm.measurePlace 35,33.1 120000 <cache>`, or without a net with `-Djdk.net.hosts.file=/dev/null`.
 *
 * What the heap is at most is the sum of what each of its pools has been, some more than all at once. */
@main def measurePlace(at: String, size: Double, cache: String): Unit = {
  val (place, folder) = (Place.read(at, size), Path.of(cache))
  val begun = System.nanoTime

  def seconds: Double = (System.nanoTime - begun) / 1e9

  def time[T](what: String)(work: => T): T = {
    val before = seconds
    val result = work
    println(f"$what: ${seconds - before}%.1f s, heap at most ${mostHeapMb} MB so far")
    result
  }

  time("open")(OsmRegion.open(place, folder, line => println(f"$seconds%7.1f $line")))
  System.gc()
  val before = usedMb
  val region = time("again")(OsmRegion.open(place, folder))
  System.gc()
  println(s"lives: ${usedMb - before} MB, all ${usedMb} MB")

  val cells = region.cells.cells
  val (sea, land) = cells.partition(region.isOpenSea)
  time(s"${land.length} cells read, ${sea.length} are open sea") {
    val (houses, bridges) = Using.resource(new SideBySide(SideBySide.usualThreads))(_.map(land.length) { i =>
      val cell = region.cell(land(i))
      (cell.buildings.length, cell.streets.count(_.isBridge))
    }).unzip
    println(s"${houses.sum} houses, ${bridges.sum} pieces of bridges")
  }
  val files = Using.resource(Files.walk(region.store.folder).nn)(_.toScala(ArraySeq)).filter(Files.isRegularFile(_))
  println(s"on the disk: ${files.length} files, ${files.map(Files.size).sum >> 20} MB")
  for ((kind, of) <- files.groupBy(file => if (file.getParent.equals(region.store.folder)) file.getFileName.toString.split('.').last else file.getParent.nn.getFileName.toString.split('.').last)) println(s"  $kind: ${of.length} files, ${of.map(Files.size).sum >> 10} kB")
}

private def heap = ManagementFactory.getMemoryPoolMXBeans.nn.asScala.filter(_.getType.nn.ordinal == MemoryType.HEAP.ordinal)

private def mostHeapMb: Long = heap.map(_.getPeakUsage.nn.getUsed).sum >> 20

private def usedMb: Long = ManagementFactory.getMemoryMXBean.nn.getHeapMemoryUsage.nn.getUsed >> 20
