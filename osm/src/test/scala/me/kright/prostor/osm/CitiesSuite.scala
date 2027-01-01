package me.kright.prostor.osm

import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

class CitiesSuite extends AnyFunSuite {
  private def first(text: String): String = Cities.named(text).headOption.map(_.title).getOrElse("none")

  test("a city is known by its name in many languages, without regard to capitals, accents and signs") {
    val known = ArraySeq(
      "Cologne, Germany" -> ArraySeq("Köln", "koln", "Cologne", " COLOGNE ", "Кёльн", "кельн"),
      "Belgrade, Serbia" -> ArraySeq("Белград", "belgrade", "Beograd", "Belgrad"),
      "New York, United States" -> ArraySeq("New York", "new-york", "Нью Йорк", "Nueva York"),
      "Łódź, Poland" -> ArraySeq("Łódź", "lodz", "Лодзь"),
      "Xian, China" -> ArraySeq("Xi'an", "Xian", "西安"),
      "Kyoto, Japan" -> ArraySeq("京都", "Киото"),
      "Rome, Italy" -> ArraySeq("Roma", "Rom", "Рим"),
      "Washington, United States" -> ArraySeq("Washington", "Вашингтон"),
      "København, Denmark" -> ArraySeq("København", "Copenhagen", "Копенгаген"),
      "Athens, Greece" -> ArraySeq("Αθήνα", "Athen"))
    for ((title, names) <- known; name <- names) assert(first(name) == title, name)
  }

  test("of several of one name the largest is taken, another by its country or region") {
    assert(first("Athens") == "Athens, Greece" && first("London") == "London, United Kingdom")
    for (text <- ArraySeq("Athens, US", "athens,usa", "Athens, United States", "Атенс, США", "Athens, Georgia")) assert(first(text) == "Athens, United States", text)
    assert(first("London, UK") == "London, United Kingdom" && first("London, Ontario") == "London, Canada" && first("Кёльн, Германия") == "Cologne, Germany")
    assert(first("Athens, Germany") == "none")
  }

  test("a disputed place is written with its region, and found by the country of either side") {
    for ((title, names) <- ArraySeq(
      "Sevastopol, Crimea" -> ArraySeq("Севастополь", "Sevastopol, Russia", "Sevastopol, Ukraine", "Севастополь, Украина", "Sevastopol, Crimea"),
      "Famagusta, Northern Cyprus" -> ArraySeq("Famagusta, Cyprus", "Famagusta, Northern Cyprus"),
      "Pristina, Kosovo" -> ArraySeq("Pristina, Serbia", "Priština, Kosovo"),
      "Srinagar, Jammu and Kashmir" -> ArraySeq("Srinagar, India", "Srinagar, Pakistan"),
      "Taipei, Taiwan" -> ArraySeq("Taipei, China", "Taipei, Taiwan"),
      "Jerusalem" -> ArraySeq("Jerusalem, Israel", "Jerusalem, Palestine"))
      ; name <- names) assert(first(name) == title, name)
    assert(Cities.named("Kherson").map(_.title) == ArraySeq("Kherson, Ukraine"))
  }

  test("each city is found by its own title, before all others") {
    val lost = Cities.all.filter(city => !Cities.named(city.title).headOption.contains(city)).map(_.title)
    assert(Cities.all.length > 7000 && lost.isEmpty)
  }

  test("a place is made of the city, and who has more of that name is told how to write them") {
    val told = mutable.ArrayBuffer.empty[String]
    val athens = Place.read("Athens", size = 3000, told = told += _)
    assert(athens.name == "Athens, Greece" && athens.halfX == 1500 && Math.abs(athens.middle.latitudeDegrees - 37.98) < 0.02)
    assert(told.length == 1 && told(0).startsWith("Athens, Greece; for another of this name write \"Athens, United States\""))
    told.clear()
    Place.read("Athens, Greece", told = told += _)
    Place.read("Paris", told = told += _)
    assert(told.isEmpty)
  }

  test("a city that is one of Places is that, in any language") {
    assert(Place.read("Белград") == Places.belgrade && Place.read("Prague, Czechia") == Places.prague && Place.read("Venezia") == Places.venice)
    assert(Place.read("rio") == Places.rio && Place.read("Manhattan") == Places.manhattan)
  }

  test("for a misspelt name, or one that is not in that country, a few near ones are proposed") {
    def refusal(text: String): String = intercept[OsmException](Place.read(text)).getMessage.nn

    for ((text, title) <- ArraySeq("Barcelonna" -> "Barcelona, Spain", "Pairs" -> "Paris, France", "Muenchen" -> "Munich, Germany", "Амстердм" -> "Amsterdam, Netherlands", "Paris, Germany" -> "Paris, France"))
      assert(refusal(text).contains(s"\"$title\"") && refusal(text).contains("48.8583, 2.2945"), text)
    for (text <- ArraySeq("", ",", "qqqqqqqq", "town.osm", "zz")) assert(!refusal(text).contains("Is it"), text)
  }

  test("a list for a field has what begins so, whole names first, then the largest, and each of them can be read") {
    assert(Place.suggest("par").head == "Paris, France" && Place.suggest("Пари").head == "Paris, France")
    assert(Place.suggest("athens, u").head == "Athens, United States")
    assert(Place.suggest("nis").head == "Niš, Serbia")
    assert(Place.suggest("ri").take(2) == ArraySeq("rio", "Rio de Janeiro, Brazil"))
    assert(Place.suggest("prag").count(_.toLowerCase.contains("prag")) == 1)
    assert(Place.suggest("").isEmpty && Place.suggest("48.8583, 2.2945").isEmpty && Place.suggest("s", most = 3).length == 3)
    for (letter <- 'a' to 'z'; text <- Place.suggest(letter.toString, most = 20)) Place.read(text)
  }
}
