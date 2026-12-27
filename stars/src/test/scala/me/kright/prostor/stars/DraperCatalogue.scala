package me.kright.prostor.stars

import me.kright.prostor.sky.Star

import java.io.{BufferedReader, InputStreamReader}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.util.zip.GZIPInputStream
import scala.collection.immutable.ArraySeq
import scala.jdk.StreamConverters.*
import scala.util.Using

/** Reads the table `heasarc_hd` of NASA: a head that names the columns, then a line an entry with `|` between them. */
object DraperCatalogue {
  /** What is beyond is the extension of 1925 and later. */
  private val last = 225300

  def read(file: Path): ArraySeq[DraperEntry] = {
    val lines = Using.resource(new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.US_ASCII))) {
      _.lines().toScala(ArraySeq)
    }
    entries(lines)
  }

  def entries(lines: ArraySeq[String]): ArraySeq[DraperEntry] = {
    val (head, data) = lines.splitAt(lines.indexOf("<DATA>"))
    val columns = head.find(_.startsWith("line[1] = ")).get.stripPrefix("line[1] = ").split(' ').zipWithIndex.toMap
    data.filter(_.contains('|')).map(line => entry(line.split("\\|", -1), columns)).filter(_.number <= last)
  }

  private def entry(words: Array[String], columns: Map[String, Int]): DraperEntry = {
    def number(name: String): Double = words(columns(name)).toDouble
    // a magnitude that is not there is -99.9
    def magnitude(name: String): Option[Double] = Option.when(number(name) > -50)(number(name))

    DraperEntry(
      number = words(columns("hd_number")).toInt,
      towards = Star.towards(Math.toRadians(number("ra")), Math.toRadians(number("dec"))),
      visual = magnitude("vmag"),
      photographic = magnitude("pgmag"),
      spectralClass = words(columns("spectral_type")),
      isVariable = words(columns("variability_flag")) == "1")
  }
}
