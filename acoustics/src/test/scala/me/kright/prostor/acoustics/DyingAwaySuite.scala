package me.kright.prostor.acoustics

import me.kright.prostor.model.Placement
import me.kright.prostor.sound.{SoundBlock, SpaceListener}
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Using

/** What dies away ends. Numbers under 1e-38 take a hundred times as long on some processors, and a block of echoes that is full of them longer than it sounds. */
class DyingAwaySuite extends AnyFunSuite {
  private val blocks = 4 * SoundBlock.rate / SoundBlock.frames

  /** a knock, and then nothing */
  private def assertEnds(next: Array[Float] => Array[Float], until: Int = blocks): Unit = {
    val heard = Array.tabulate(until)(block => next(Array.tabulate(SoundBlock.frames)(i => if (block == 0 && i < 10) 1f else 0f)).clone())
    assert(heard.head.exists(_ != 0))
    // a block may end in them, for they are looked for once a block
    assert(heard.drop(2).forall(_.forall(x => x == 0 || Math.abs(x) > java.lang.Float.MIN_NORMAL)) && heard.last.forall(_ == 0))
  }

  test("the filters of shadows and of what walls take") {
    val shadow = new ShadowFilter
    shadow.aim(0.9, 0.5, 0.1)
    assertEnds { samples => shadow.process(samples); samples }
    val bands = new BandGains
    assertEnds { samples =>
      val sum = new Array[Float](samples.length)
      bands.addTo(sum, samples, 0.9, 0.5, 0.1)
      sum
    }
  }

  test("a number that glides to 0 gets there") {
    val gliding = new GlidingNumbers(1, share = 0.1)
    gliding.follow(Array(1.0))
    val values = Array.fill(1000) { gliding.follow(Array(0.0)); gliding.now(0) }
    assert(values.forall(x => x == 0 || x > 1e-30) && values.last == 0)
  }

  test("the hum of a room") {
    val place = new EchoPlace
    place.begin()
    val listener = new SpaceListener
    listener.x = 3
    listener.from = 1
    listener.to = 1
    listener.right = new Array[Float](SoundBlock.frames)
    val hum = new Hum(Array(place))
    val room = new Array[Double](Hum.numbers)
    room(Hum.closure) = 1
    room(Hum.rate) = 20
    for (side <- Seq(Hum.length, Hum.width, Hum.height)) room(side) = 8
    assertEnds({ samples =>
      System.arraycopy(samples, 0, place.input, 0, samples.length)
      listener.left = new Array[Float](SoundBlock.frames)
      hum.follow(room)
      hum.addTo(listener, isKnown = true)
      listener.left
    }, until = 4 * blocks)
  }

  test("the library folds as if there were none, and gives the thread its own mode back") {
    Using.resource(new PhononContext) { context =>
      Using.resource(new Walls(context)) { walls =>
        walls.add(Built.town, Placement.at(0, 0, 0))
        walls.applyChanges()
        Using.resource(new PhononSimulator(context, walls, AcousticQuality.Light)) { simulator =>
          for (i <- 0 until AcousticQuality.Light.places) simulator.place(i, isUsed = i == 0, 2, 1.7, 1)
          def loudest(pressure: Float): Float = {
            simulator.run(0, 1.7, 0, areMirrored = true)
            Using.resource(new PhononEcho(context, simulator.params(0), simulator.samples)) { echo =>
              val input = Array.tabulate(SoundBlock.frames)(i => if (i % 7 == 0) pressure else 0f)
              Array.fill(100) { echo.fold(input); echo.channels.map(_.map(Math.abs(_)).max).max }.max
            }
          }
          assert(loudest(1) > 0 && loudest(1e-38f) == 0)
        }
      }
    }
    val least = java.lang.Float.MIN_NORMAL
    assert(Array.fill(2)(least).map(_ * 0.5f).forall(_ > 0))
  }
}
