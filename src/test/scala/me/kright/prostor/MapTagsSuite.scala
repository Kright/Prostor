package me.kright.prostor

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}
import scala.jdk.StreamConverters.*
import scala.util.Using

/** Who draws a town takes any that is told by the fields of a `RegionCell`, and not only one of OpenStreetMap. By the texts alone. */
class MapTagsSuite extends AnyFunSuite {
  private val root = Path.of("").toAbsolutePath
  private val read = """\.tags\b|\btags[.(]""".r

  private def readersIn(folder: String, atLeast: Int = 20): Set[String] = {
    val files = Using.resource(Files.walk(root.resolve(folder)))(_.toScala(Vector)).filter(_.toString.endsWith(".scala"))
    assert(files.size > atLeast)
    files.filter(file => Files.readString(file).linesIterator.filterNot(_.trim.startsWith("*")).exists(read.findFirstIn(_).nonEmpty)).map(_.getFileName.toString.stripSuffix(".scala")).toSet
  }

  test("neither a region nor who draws it reads a tag, whoever told it") {
    assert(readersIn("region/src/main").isEmpty)
    assert(readersIn("scenery/src/main").isEmpty)
  }

  test("of the program about cities only the table of what a map tells reads them") {
    assert(readersIn("examples/city/src/main", atLeast = 5) == Set("CityCount"))
  }

  test("those who understand the tags of the map are named here") {
    val planners = Set("BuildingPlanner", "StreetPlanner", "CellReader", "MapKinds", "MapFields", "TagNumbers", "UsualWalls")
    assert(readersIn("osm/src/main").intersect(filesOf("source") ++ filesOf("land")).nonEmpty)
    assert(readersIn("osm/src/main") -- filesOf("source") -- filesOf("land") == planners)
  }

  private def filesOf(part: String): Set[String] =
    Using.resource(Files.list(root.resolve(s"osm/src/main/scala/me/kright/prostor/osm/$part")))(_.toScala(Vector)).map(_.getFileName.toString.stripSuffix(".scala")).toSet
}
