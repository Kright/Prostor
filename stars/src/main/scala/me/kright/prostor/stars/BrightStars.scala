package me.kright.prostor.stars

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.sky.Star

import java.nio.charset.StandardCharsets
import scala.util.Using

/** The stars an eye can see from the Earth, to a magnitude of 6.5, as the Henry Draper Catalogue has them. */
object BrightStars {
  /** Read anew at each call. The brightest is the first, so `take` leaves the ones to be seen from a town. */
  def load(): FlatArray[Star] = {
    val file = BrightStars.getClass.getResourceAsStream("stars.txt")
    if (file == null) throw new IllegalStateException("stars.txt is not beside the classes of prostor-stars")
    Using.resource(file) { bytes =>
      new String(bytes.readAllBytes(), StandardCharsets.US_ASCII).linesIterator.filter(!_.startsWith("#")).map(star).to(FlatArray)
    }
  }

  private def star(line: String): Star = {
    val words = line.split(' ')
    Star.of(
      rightAscension = Math.toRadians(words(1).toDouble),
      declination = Math.toRadians(words(2).toDouble),
      magnitude = words(3).toDouble,
      colorIndex = words(4).toDouble)
  }
}
