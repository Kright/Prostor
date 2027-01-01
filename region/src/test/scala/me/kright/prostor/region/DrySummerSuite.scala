package me.kright.prostor.region

import me.kright.prostor.region.surface.DrySummer
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class DrySummerSuite extends AnyFunSuite {
  test("Nicosia, Los Angeles and Santiago are dry, Prague, New York and Tokyo are not, and it changes slowly between") {
    for ((latitude, longitude) <- ArraySeq((35.17, 33.36), (34.05, -118.24), (-33.45, -70.67))) assert(DrySummer.at(GeoPoint.ofDegrees(latitude, longitude)) > 0.8)
    for ((latitude, longitude) <- ArraySeq((50.09, 14.42), (40.71, -74.0), (35.68, 139.77))) assert(DrySummer.at(GeoPoint.ofDegrees(latitude, longitude)) == 0)
    assert(DrySummer.at(null) == 0)
    for (step <- 0 until 100; south = 36 + 0.1 * step) assert(Math.abs(DrySummer.at(GeoPoint.ofDegrees(south, 15)) - DrySummer.at(GeoPoint.ofDegrees(south + 0.1, 15))) < 0.1)
  }

  test("green ground gets yellow where it is dry, asphalt stays, and where it is not dry each colour is the same to the bit") {
    for (cover <- GroundCover.values) assert(DrySummer.tinted(cover.color, cover, dryness = 0) eq cover.color)
    for (cover <- ArraySeq(GroundCover.Meadow, GroundCover.Yard, GroundCover.Field, GroundCover.Litter)) {
      val dry = DrySummer.tinted(cover.color, cover, dryness = 1)
      assert(dry.r > dry.g && dry.g > 1.5 * dry.b && dry.g > cover.color.g, cover)
    }
    assert(DrySummer.tinted(GroundCover.Asphalt.color, GroundCover.Asphalt, dryness = 1) == GroundCover.Asphalt.color)
  }
}
