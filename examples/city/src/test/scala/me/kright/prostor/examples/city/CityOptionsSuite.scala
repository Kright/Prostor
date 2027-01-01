package me.kright.prostor.examples.city

import me.kright.prostor.osm.OsmException
import me.kright.prostor.scenery.MadeCity
import org.scalatest.funsuite.AnyFunSuite

class CityOptionsSuite extends AnyFunSuite {
  test("without a word it is Prague, and the camera flies round it") {
    val options = CityOptions.read(Seq())
    assert(options.place.name.toLowerCase.contains("prag") && options.view == null && !options.showsMenu && !options.isCount)
  }

  test("a place, a size and an hour are read") {
    val options = CityOptions.read(Seq("at=50.0865,14.4114", "size=1200", "hour=18.5", "view=street", "window=800x600", "menu"))
    assert(options.hour == 18.5 && Option(options.view).contains("street") && options.width == 800 && options.height == 600 && options.showsMenu)
    assert(options.place.cells.columns < CityOptions.read(Seq("at=50.0865,14.4114", "size=4000")).place.cells.columns)
  }

  test("a view may be told by numbers, and there is an eye for each that is taken") {
    val city = MadeCity(side = 1000, housesInCell = 1)
    val views = new CityViews(city)
    val options = CityOptions.read(Seq("view=-40,120,1.7>30,80.5,1.7"))
    val eye = views.named(options.view.nn).nn
    assert(eye.place.x == -40 && eye.place.z == 120 && Math.abs(eye.place.y - city.heights.bed(-40, 120) - 1.7) < 1e-9)
    assert(CityViews.names.forall(views.named(_) != null))
  }

  for ((word, told) <- Seq("hour=25" -> "a number from", "tea=2" -> "there are", "view=cellar" -> "roofs", "view=a>b" -> "x,z,height", "view=10,20,30" -> "x,z,height", "view=1,2,3>" -> "x,z,height", "view=1,2,3>1,2,0" -> "x,z,height", "window=big" -> "1600x900", "at=nowhere in the world" -> "")) test(s"$word is refused in words") {
    val refused = intercept[OsmException](CityOptions.read(Seq(word)))
    assert(refused.getMessage.nn.contains(told) && refused.getMessage.nn.length > 10)
  }
}
