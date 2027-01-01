package me.kright.prostor.examples.city

import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{OsmRegion, Place, RegionStore}
import me.kright.prostor.region.RegionGround
import me.kright.prostor.scenery.GroundPicture
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files

class CityGroundSuite extends AnyFunSuite {
  private val cache = UserFolders.ofEngine.cache.resolve("osm")

  for (name <- Vector("prague", "manhattan")) test(s"$name carries at the height at which it is drawn") {
    val place = Place.read(name)
    assume(Files.isDirectory(cache.resolve("fetched").resolve(RegionStore.of(place, cache).key)), "its map is not on this disk")
    val region = OsmRegion.open(place, cache)
    val ground = new RegionGround(region, executor = null)
    val told = region.cells.cells.map(GroundPicture.compare(ground, _, places = 1500))
    val wrong = told.flatMap(_.wrong)
    info(s"${told.map(_.onBridge).sum} places on bridges, ${told.map(_.underBridge).sum} under them")
    assert(wrong.isEmpty, wrong.take(30).mkString(s"${wrong.size}\n", "\n", ""))
    assert(told.map(_.onBridge).sum > 100 && told.map(_.underBridge).sum > 20)
  }
}
