package me.kright.prostor.stars

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

/** Takes the Henry Draper Catalogue from NASA and writes `stars.txt`: `sbt "stars/Test/runMain me.kright.prostor.stars.fetchStars"`. The 11 MB of the
 * catalogue stay in `stars/target/draper`. */
@main def fetchStars(): Unit = {
  val file = new Downloads(Path.of("target/draper")).fetched("https://heasarc.gsfc.nasa.gov/FTP/heasarc/dbase/tdat_files/heasarc_hd.tdat.gz")
  val stars = new StarRules(DraperCatalogue.read(file)).stars
  val header = ArraySeq(
    "# The Henry Draper Catalogue, Annie J. Cannon and Edward C. Pickering, 1918-1924, by fetchStars of prostor-stars; public domain",
    "# number of the catalogue, right ascension and declination of J2000 in degrees, magnitude, B - V")
  Files.writeString(Path.of("src/main/resources/me/kright/prostor/stars/stars.txt"), (header ++ stars.map(line)).mkString("", "\n", "\n"))
  println(s"${stars.length} stars, in all as bright as ${-2.5 * Math.log10(stars.map(star => Math.pow(10, -0.4 * star.magnitude)).sum)}")
}

private def line(star: SnapshotStar): String = {
  val at = star.towards
  val rightAscension = (Math.toDegrees(Math.atan2(at.y, at.x)) + 360) % 360
  "%d %.3f %.3f %.2f %.2f".formatLocal(java.util.Locale.ROOT, star.number, rightAscension, Math.toDegrees(Math.asin(at.z)), star.magnitude, star.colour)
}
