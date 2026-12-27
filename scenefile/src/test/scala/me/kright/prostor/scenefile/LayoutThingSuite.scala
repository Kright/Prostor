package me.kright.prostor.scenefile

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.{LinearColor, Placement, SolidShape}
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class LayoutThingSuite extends AnyFunSuite {
  private val post = LayoutThing("post", at = Pga3dPoint(0, 0, 0))

  private def isClose(a: Placement, b: Placement): Boolean =
    (a.pose.origin - b.pose.origin).norm < 1e-4 && (a.pose.axisX - b.pose.axisX).norm < 3e-5 && (a.pose.axisY - b.pose.axisY).norm < 3e-5 && Math.abs(a.scale / b.scale - 1) < 1e-5

  test("a place that is put is rounded: 0.1 mm, 1e-5 radians, six digits of the scale") {
    val put = post.moved(Placement.at(1.23456789, -0.00004, 1e6 + 0.12344, yaw = 0.123456789, scale = 0.00123456789, pitch = -0.5000049, bank = 1.0000051))
    assert(put.line == """{"thing":"post","at":[1.2346,0,1000000.1234],"yaw":0.12346,"pitch":-0.5,"bank":1.00001,"scale":0.00123457}""")
    assert(post.moved(Placement.at(-0.00006, 0, 0)).at.x == -0.0001)
  }

  test("any place is put within the rounding, and putting it there again changes nothing") {
    val random = new Random(5)
    val edges = Vector(0.0, Math.PI / 2, Math.PI, 1.5708, 1.57079, 3.14159, 3.1416, 1e-9)
    def angle(): Double = if (random.nextInt(3) > 0) random.between(-4.0, 4.0) else edges(random.nextInt(edges.size)) * (if (random.nextBoolean()) 1 else -1)

    for (_ <- 0 until 20_000) {
      val to = Placement.at(random.between(-1e5, 1e5), random.between(-1.0, 1.0), 0, angle(), Math.exp(random.nextGaussian() * 3), angle(), angle())
      val put = post.moved(to)
      assert(isClose(put.place, to), to)
      assert(put.moved(put.place) eq put)
      assert(put.moved(put.place.copy(pose = put.place.pose * -1.0)) eq put, "the same turn by the other sign")
    }
  }

  test("a drag along x leaves the numbers of a hand alone, finer ones than the rounding too") {
    val byHand = LayoutThing("post", at = Pga3dPoint(1.23456789, 2.000000001, 3), yaw = 7, pitch = 1.5708, bank = 0.1234567, scale = 1.23456789)
    val dragged = byHand.moved(byHand.place.copy(pose = Pga3dTranslator.addVector(Pga3dVector(1, 0, 0)).geometric(byHand.place.pose)))
    assert(dragged == byHand.copy(at = Pga3dPoint(2.2346, 2.000000001, 3)))
  }

  test("half a turn is always the same number, and a turn back is none") {
    for (yaw <- Vector(Math.PI, -Math.PI, 3 * Math.PI, 3.141594, -3.141594)) assert(post.moved(Placement.at(0, 0, 0, yaw)).yaw == 3.14159)
    assert(post.moved(Placement.at(0, 0, 0, yaw = 1)).moved(Placement.at(0, 0, 0, yaw = 2 * Math.PI)).line == post.line)
  }

  test("what looks straight up has a yaw and no bank") {
    val put = post.moved(Placement.at(0, 0, 0, yaw = 1, pitch = Math.PI / 2, bank = 0.25))
    assert(put.pitch == 1.5708 && put.bank == 0 && Math.abs(put.yaw - 0.75) < 1e-5)
  }

  test("a shape is told by the name of the field with its size, before its place") {
    val wall = LayoutThing("wall", LayoutShape(SolidShape.Box, Pga3dVector(12, 2.4, 0.3), hasGrid = true), Placement.at(0, 0, 4))
    assert(wall.line == """{"thing":"wall","box":[12,2.4,0.3],"grid":true,"at":[0,0,4]}""")
    val roof = LayoutThing("roof", LayoutShape(SolidShape.Ramp, Pga3dVector(6, 1.5, 4), LayoutMaterial(LinearColor(0.5, 0.1, 0.05))), Placement.at(0, 2.4, 4, yaw = 1))
    assert(roof.line == """{"thing":"roof","ramp":[6,1.5,4],"material":{"color":[0.5,0.1,0.05]},"at":[0,2.4,4],"yaw":1}""")
    for (kind <- SolidShape.values) {
      val thing = LayoutThing("a", LayoutShape(kind, Pga3dVector(1, 2, 3)), Placement.id)
      assert(thing.line == s"""{"thing":"a","${kind.toString.toLowerCase}":[1,2,3],"at":[0,0,0]}""" && !thing.isPlace)
    }
    assert(post.isPlace && !LayoutThing("car", "car", Placement.id).isPlace)
  }

  test("a shape that is scaled becomes larger, by 0.1 mm at least, and has no scale; a number that does not change stays as fine as it was") {
    val beam = LayoutThing("beam", LayoutShape(SolidShape.Cylinder, Pga3dVector(0.333333, 2, 0.0002)), Placement.id)
    val larger = beam.moved(Placement.at(1, 0, 0, scale = 1.5))
    assert(larger.shape.nn.size == Pga3dVector(0.5, 3, 0.0003) && larger.scale == 1 && larger.at.x == 1)
    assert(beam.moved(Placement.at(1, 0, 0)).shape.nn.size == beam.shape.nn.size)
    assert(beam.moved(Placement.at(0, 0, 0, scale = 1e-6)).shape.nn.size == Pga3dVector(0.0001, 0.0001, 0.0001))
    assert(beam.moved(beam.place) eq beam)
  }

  test("a lamp is an object in the line of its thing, what is as by default is left out, and a scale does nothing to it") {
    val lamp = LayoutThing("lamp", LayoutLamp(candela = 800, kelvin = 2700, inner = 0.4, outer = 0.6), Placement.at(2, 3, 0, pitch = -Math.PI / 2))
    assert(lamp.line == """{"thing":"lamp","lamp":{"candela":800,"kelvin":2700,"inner":0.4,"outer":0.6},"at":[2,3,0],"pitch":-1.5708}""" && !lamp.isPlace)
    val disco = LayoutThing("disco", LayoutLamp(candela = 50, reach = 7.5, color = LinearColor(1, 0, 0.5)), Placement.id)
    assert(disco.line == """{"thing":"disco","lamp":{"candela":50,"reach":7.5,"color":[1,0,0.5]},"at":[0,0,0]}""")
    assert(Layout.parse(s"{\"layout\":1}\n${disco.line}\n${lamp.line}\n").things.values.toSeq == Seq(disco, lamp))
    val moved = lamp.moved(Placement.at(5, 3, 0, scale = 4, pitch = -1.5708))
    assert(moved == lamp.copy(at = Pga3dPoint(5, 3, 0)) && (lamp.moved(lamp.place) eq lamp))
  }

  test("a cone that is opened keeps the share at which its light begins to fall, any angle gives a lamp that a file may have, and there and back is the same to the rounding") {
    val lamp = LayoutLamp(candela = 800, inner = 0.4, outer = 0.8)
    assert(lamp.opened(0.6) == lamp.copy(inner = 0.3, outer = 0.6) && (lamp.opened(0.800001) eq lamp) && lamp.falling(0.123456) == lamp.copy(inner = 0.12346))
    assert(LayoutLamp(candela = 1).opened(1) == LayoutLamp(candela = 1, outer = 1) && LayoutLamp(candela = 1).falling(1) == LayoutLamp(candela = 1))
    val random = new Random(4)
    for (_ <- 0 until 10_000) {
      val any = LayoutLamp(candela = 1, outer = 1e-6 + random.nextDouble() * 3).opened(random.between(-1.0, 4.0)).falling(random.between(-1.0, 4.0)).opened(random.between(-1.0, 4.0))
      val end = any.outer.nn
      assert(any.inner >= 0 && any.inner < end && end <= Math.PI && end >= 0.0087)
    }
    for (first <- Seq(0.02, 0.8, Math.PI); second <- Seq(0.02, 0.8, Math.PI)) {
      val back = lamp.opened(first).opened(second).opened(first)
      assert(Math.abs(back.inner - lamp.opened(first).inner) < 2e-3)
    }
  }
}
