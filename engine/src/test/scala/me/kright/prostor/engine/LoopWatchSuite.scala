package me.kright.prostor.engine

import game.DeepProgram
import me.kright.prostor.near.NearProgram
import org.scalatest.funsuite.AnyFunSuite

import java.util.concurrent.{LinkedBlockingQueue, TimeUnit}
import scala.util.Using

class LoopWatchSuite extends AnyFunSuite {
  private def readTheMap(seconds: Double): Unit = Thread.sleep((seconds * 1e3).toLong)

  test("a loop that stands is told of once, with the place it stands at, and again when it stands again") {
    val told = new LinkedBlockingQueue[String]()
    Using.resource(new LoopWatch("Drive", Thread.currentThread, told.add(_), patience = 0.2)) { watch =>
      readTheMap(0.5)
      assert(told.isEmpty, "there is no window yet")
      for (_ <- 0 until 2) {
        watch.answered()
        readTheMap(0.9)
        val message = told.poll(20, TimeUnit.SECONDS).nn
        assert(message.startsWith("Drive: no turn of its loop for 0.2 s") && message.contains("LoopWatchSuite.readTheMap") && !message.contains("java.lang.Thread"))
        assert(told.isEmpty)
      }
      watch.answered()
      assert(watch.longest >= 0.9)
      watch.reset()
      assert(watch.longest == 0)
    }
  }

  test("the line of the program is there, however deep in the engine the loop stands") {
    val told = new LinkedBlockingQueue[String]()
    def deeper(calls: Int): Int = if (calls == 0) { readTheMap(0.6); 0 } else 1 + deeper(calls - 1)
    Using.resource(new LoopWatch("Drive", Thread.currentThread, told.add(_), patience = 0.2)) { watch =>
      for (calls <- Seq(0, 30)) {
        watch.answered()
        DeepProgram.readTheMap(() => deeper(calls))
        val lines = told.poll(20, TimeUnit.SECONDS).nn.linesIterator.drop(1).toSeq
        assert(lines.count(_.contains("game.DeepProgram$.readTheMap(DeepProgram.scala:5)")) == 1)
        assert((lines.size == 10 && lines(8) == "  …") == (calls == 30))
      }
    }
  }

  test("a program in a package beside the engine's is told from it by where its thread began") {
    val told = new LinkedBlockingQueue[String]()
    def deeper(calls: Int): Unit = if (calls == 0) readTheMap(0.6) else { deeper(calls - 1); assert(calls > 0) }
    val loop = new Thread(new NearProgram(() => deeper(30)))
    Using.resource(new LoopWatch("Drive", loop, told.add(_), patience = 0.2)) { watch =>
      loop.start()
      watch.answered()
      val lines = told.poll(20, TimeUnit.SECONDS).nn.linesIterator.toSeq
      assert(lines.last.contains("me.kright.prostor.near.NearProgram.run"))
      loop.join()
    }
  }
}
