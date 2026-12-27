package me.kright.prostor

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}
import scala.io.{Codec, Source}
import scala.util.Using

/** `libraries.txt` is written by `build.sbt`: a line for each library that is resolved, with all that comes along. */
class ThirdPartySuite extends AnyFunSuite {
  private val document = Files.readString(Path.of("THIRD-PARTY.md"))
  private val ofPrograms = resolved("program")
  private val ofTestsAlone = resolved("test").filterNot(ofPrograms.contains)

  test("the first table of THIRD-PARTY.md has each library that a program gets, in the version it gets, and no other") {
    assertSame(rowsUnder("What a program gets"), ofPrograms)
  }

  test("the table of tests and the build has each library that a program does not get, and no other") {
    assertSame(rowsUnder("For tests and the build alone"), ofTestsAlone)
  }

  test("NOTICES.txt is for the versions that a program gets") {
    val notices = Files.readString(Path.of("NOTICES.txt"))
    val absent = rowsUnder("What a program gets").map(row => s"${row.title} ${row.version}").filterNot(notices.contains)

    assert(absent.isEmpty, "look at the texts of these again, and at what their natives hold")
  }

  private def assertSame(rows: Vector[ThirdPartyRow], libraries: Vector[ResolvedLibrary]): Unit = {
    val unnamed = libraries.filterNot(library => rows.exists(_.names(library)))
    val gone = rows.flatMap(row => row.patterns.filterNot(pattern => libraries.exists(library => row.copy(patterns = Vector(pattern)).names(library))).map(pattern => s"${row.title} ${row.version}: $pattern"))

    assert(unnamed.isEmpty, "resolved by the build and not in the table")
    assert(gone.isEmpty, "in the table and not resolved by the build")
  }

  private def rowsUnder(heading: String): Vector[ThirdPartyRow] = {
    val rows = document.linesIterator.dropWhile(_ != s"## $heading").drop(1).takeWhile(!_.startsWith("## ")).filter(_.startsWith("| ")).drop(1).toVector
    for (row <- rows) yield {
      val cells = row.split('|').map(_.trim.nn)
      ThirdPartyRow(title = cells(1).stripPrefix("[").takeWhile(!"]:".contains(_)), version = cells(2), patterns = "`([^`]+)`".r.findAllMatchIn(cells(1)).map(_.group(1).nn).toVector)
    }
  }

  private def resolved(use: String): Vector[ResolvedLibrary] =
    Using.resource(Source.fromInputStream(getClass.getResourceAsStream("libraries.txt").nn)(using Codec.UTF8))(_.getLines().toVector)
      .map(_.split(' ')).collect { case Array(`use`, name, version) => ResolvedLibrary(name, version) }
}
