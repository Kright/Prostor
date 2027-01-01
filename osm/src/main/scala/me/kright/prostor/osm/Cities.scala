package me.kright.prostor.osm

import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.io.{Codec, Source}
import scala.util.Using

/** Some 7000 larger towns of the world by their names, without a server. A text is a name in any of the languages that [[City.otherNames]] has, without regard to capitals and accents,
 * and behind a comma the beginning of a country, its code or a region: `Köln`, `paris, us`, `London, Ontario`. */
object Cities {
  /** the largest first */
  val all: ArraySeq[City] = Using.resource(Source.fromInputStream(getClass.getResourceAsStream("cities.txt").nn)(using Codec.UTF8)) { source =>
    val seen = mutable.Set.empty[(String, String)]
    ArraySeq.from(source.getLines().map(_.split("\t", -1)).map { case Array(name, latitude, longitude, codes, region, population, others) =>
      val isDisputed = codes.startsWith("*")
      val countries = ArraySeq.from(codes.stripPrefix("*").split(' '))
      val land = if (isDisputed) region else LandNames.english(countries.head)
      val isFirst = seen.add((PlainName.of(name), land))
      val title = ((if (isFirst || region.isEmpty) ArraySeq(name) else ArraySeq(name, region)) :+ land).distinct
      City(name, GeoPoint.ofDegrees(latitude.toDouble, longitude.toDouble), countries, isDisputed, region, population.toInt, if (others.isEmpty) ArraySeq.empty else ArraySeq.from(others.split('|')), title.mkString(", "))
    })
  }

  /** All of that name, the largest first. */
  def named(text: String): ArraySeq[City] = {
    val asked = new CityQuestion(text)
    all.filter(city => city.plainNames.contains(asked.name) && asked.fits(city))
  }

  /** Whose name begins so: first those that are called just that, then the others, the largest first. */
  def beginning(text: String): ArraySeq[City] = {
    val asked = new CityQuestion(text)
    if (asked.name.isEmpty) return ArraySeq.empty
    val (whole, longer) = all.filter(city => city.plainNames.exists(_.startsWith(asked.name)) && asked.fits(city)).partition(_.plainNames.contains(asked.name))
    whole ++ longer
  }

  /** For a name that is misspelt, or a town that is not in that country: a few that may be meant, none for what is like no name. */
  def like(text: String, most: Int = 3): ArraySeq[City] = {
    val asked = new CityQuestion(text)
    val allowed = Math.min((asked.name.length + 1) / 4, 3)
    all.map(city => (city = city, wrong = city.plainNames.iterator.filter(name => Math.abs(name.length - asked.name.length) <= allowed).map(PlainName.distance(_, asked.name)).minOption.getOrElse(Int.MaxValue)))
      .filter(_.wrong <= allowed).sortBy(found => (found.wrong, !asked.fits(found.city))).take(most).map(_.city)
  }
}
