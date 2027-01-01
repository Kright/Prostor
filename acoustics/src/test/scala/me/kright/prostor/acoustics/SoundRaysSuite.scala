package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.util.withLock
import me.kright.prostor.model.Placement
import me.kright.prostor.sound.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.management.ManagementFactory
import java.util.concurrent.{CountDownLatch, TimeUnit}
import scala.collection.mutable.ArrayBuffer
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** The thread of the rays beside one that mixes, as with a card. */
class SoundRaysSuite extends AnyFunSuite {
  private val carBox = Pga3dAABB(Pga3dPoint(-1, -1, -2), Pga3dPoint(1, 0.5, 2))
  private val head = Pga3dTranslator.addVector(Pga3dVector(0, 1.7, 0)).toMotor

  private def raysAlive: Int = Thread.getAllStackTraces.nn.keySet.nn.asScala.count(thread => thread.getName == "sound rays" && thread.isAlive)

  /** mixes on a thread of its own until the body is over */
  private def beside(sound: SoundWorld, frame: Int => Unit = _ => ())(body: => Unit): Unit = {
    val mixer = new MixerByHand(sound, isRecorded = false)
    @volatile var isOver = false
    var isFinite = true
    val thread = Thread.ofPlatform.start { () =>
      var i = 0
      while (!isOver) {
        frame(i)
        mixer.frame(head, blocks = 3)
        isFinite &= mixer.isFinite
        i += 1
      }
    }.nn
    try body finally {
      isOver = true
      thread.join()
    }
    assert(isFinite && !sound.report.contains("failed"), sound.report)
  }

  private def waitFor(what: String)(condition: => Boolean): Unit = {
    val until = System.nanoTime() + 5_000_000_000L
    while (!condition && System.nanoTime() < until) Thread.sleep(5)
    assert(condition, what)
  }

  test("a head alone has no thread; the first wall brings one, and it ends with the world") {
    assert(raysAlive == 0)
    val acoustics = new AcousticWorld(AcousticQuality.Light, Ears.Headphones)
    assert(raysAlive == 0)
    val standing = acoustics.add(Built.town)
    assert(raysAlive == 1)
    acoustics.close()
    assert(raysAlive == 0)
    standing.close()
    acoustics.add(Built.town).close()
    acoustics.addMoving(carBox, AcousticMaterial.steel).close()
    assert(raysAlive == 0)
  }

  test("shadows and echoes are found while others mix, and a wall that is closed is forgotten") {
    val sound = new SoundWorld
    Using.resource(new AcousticWorld(AcousticQuality.Usual, Ears.Headphones)) { acoustics =>
      sound.space = acoustics
      val source = sound.play(Built.hiss(), Pga3dPoint(0, 1.7, 20), levelDb = 90, isLooped = true)
      beside(sound) {
        val wall = acoustics.add(Built.box("a wall", AcousticMaterial.concrete, Pga3dPoint(-30, 0, 5), Pga3dPoint(30, 30, 6)))
        waitFor("a shadow comes")("a wall".equals(source.behind) && source.passing < 0.01)
        assert(acoustics.lines.size == 12 + 6)
        wall.close()
        waitFor("and goes")(source.passing == 1 && source.behind == null)
        val lorry = acoustics.addMoving(carBox, AcousticMaterial.steel, "a lorry")
        lorry.move(Pga3dTranslator.addVector(Pga3dVector(0, 1.7, 10)).toMotor)
        waitFor("a lorry between")("a lorry".equals(source.behind))
        assert(acoustics.lines.size == 12 && acoustics.lines(0).a.z >= 8)
        lorry.close()
        waitFor("is gone")(source.passing == 1)
      }
    }
  }

  test("walls come and go, and the world is closed, at any moment and in any order") {
    val random = new java.util.Random(1)
    for (round <- 0 until 40) {
      val sound = new SoundWorld
      val acoustics = new AcousticWorld(AcousticQuality.values(round % 3), if (round % 2 == 0) Ears.Headphones else Ears.Speakers)
      sound.space = acoustics
      val sources = Seq.tabulate(16)(i => sound.play(Built.hiss(), Pga3dPoint(i - 8, 1.7, 3), levelDb = 80, isLooped = true))
      beside(sound, frame => for ((source, i) <- sources.zipWithIndex) source.place = Pga3dPoint(i - 8, 1.7, 3 + (frame * (i % 3)) % 100)) {
        val town = acoustics.add(Built.town, Placement.id)
        val box = acoustics.addMoving(carBox, AcousticMaterial.steel)
        val others = for (i <- 0 until 5) yield {
          Thread.sleep(random.nextInt(8))
          box.move(Pga3dTranslator.addVector(Pga3dVector(i, 0, 2)).toMotor)
          acoustics.add(Built.box("wall", AcousticMaterial.brick, Pga3dPoint(-3, 0, 10.0 + i), Pga3dPoint(3, 3, 10.5 + i)))
        }
        others.take(3).foreach(_.close())
        if (round % 4 == 0) town.close()
        Thread.sleep(random.nextInt(30))
        acoustics.close()
        town.close()
        others.foreach(_.close())
        box.close()
      }
      assert(raysAlive == 0)
    }
  }

  /** 16 sources in a town, mixed on this thread as fast as it goes */
  private def inTown(body: (AcousticWorld, MixerByHand) => Unit): Unit = {
    val sound = new SoundWorld
    Using.resource(new AcousticWorld(AcousticQuality.Finest, Ears.Headphones)) { acoustics =>
      sound.space = acoustics
      for (i <- 0 until 16) sound.play(Built.hiss(), Pga3dPoint(i - 8, 1.7, 3), levelDb = 80, isLooped = true)
      acoustics.add(Built.town)
      val mixer = new MixerByHand(sound, isRecorded = false)
      for (_ <- 0 until 1500) mixer.frame(head, blocks = 1)
      body(acoustics, mixer)
    }
  }

  // Both without a clock: beside other programs a block takes up to ten times as long, by the time of the processor too, and nobody has waited.
  test("the mixer never waits for the rays: among walls that come and go its thread is not once blocked or parked") {
    inTown { (acoustics, mixer) =>
      @volatile var isOver = false
      @volatile var changes = 0
      val builder = Thread.ofPlatform.start { () =>
        while (!isOver) {
          acoustics.add(Built.town, Placement.at(500, 0, 0)).close()
          changes += 1
        }
      }.nn
      def waits: Long = {
        val told = ManagementFactory.getThreadMXBean.nn.getThreadInfo(Thread.currentThread.threadId).nn
        told.getBlockedCount + told.getWaitedCount
      }
      val before = waits
      val times = ArrayBuffer[Double]()
      while (times.size < 6000 || changes < 200) times += 1000 * ProcessorTime.of(mixer.frame(head, blocks = 1))
      val waited = waits - before
      isOver = true
      builder.join()
      val sorted = times.sorted
      info(f"it waited $waited times in ${times.size} blocks and $changes changes; half of the blocks under ${sorted(times.size / 2)}%.2f ms, 99 of 100 under ${sorted(times.size * 99 / 100)}%.2f")
      assert(waited == 0)
    }
  }

  test("the mixer goes on while the rays are held in the middle of their work, and does not spin for them either") {
    inTown { (acoustics, mixer) =>
      val (isHeld, isMixed) = (new CountDownLatch(1), new CountDownLatch(1))
      @volatile var isMixedInTime = false
      val holder = Thread.ofPlatform.start { () =>
        acoustics.working.withLock {
          isHeld.countDown()
          isMixedInTime = isMixed.await(60, TimeUnit.SECONDS)
        }
      }.nn
      isHeld.await()
      for (_ <- 0 until 300) mixer.frame(head, blocks = 1)
      isMixed.countDown()
      holder.join()
      assert(isMixedInTime)
    }
  }
}
