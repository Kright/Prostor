package me.kright.prostor.vulkan

import org.scalatest.Args
import org.scalatest.events.{Event, TestFailed}
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}
import java.util.UUID
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

class VulkanSeenCardsSuite extends AnyFunSuite {
  private val discrete = (uuid = new UUID(1, 1), name = "Card 9000 (rev 2)")
  private val twin = (uuid = new UUID(1, 2), name = "Card 9000 (rev 2)")
  private val software = (uuid = new UUID(2, 1), name = "software")

  private def withFile(body: Path => Unit): Unit = {
    val file = Files.createTempFile("seen-cards", ".txt")
    try body(file) finally Files.delete(file)
  }

  test("a card is lost for whoever comes after it was seen, in another process too, and one of two equal cards is lost as well") {
    withFile { file =>
      assert(new VulkanSeenCards(file).lost(ArraySeq(software)).isEmpty)
      assert(new VulkanSeenCards(file).lost(ArraySeq(discrete, twin, software)).isEmpty)
      assert(new VulkanSeenCards(file).lost(ArraySeq(software, discrete, twin)).isEmpty)
      assert(new VulkanSeenCards(file).lost(ArraySeq(software, twin)) == ArraySeq(discrete.name))
      assert(new VulkanSeenCards(file).lost(ArraySeq.empty) == ArraySeq(software.name, discrete.name))
    }
  }

  test("a machine that never had a card loses none") {
    withFile { file =>
      for (_ <- 1 to 2) assert(new VulkanSeenCards(file).lost(ArraySeq.empty).isEmpty)
    }
  }

  test("a suite without a card seen before fails by the names of its tests") {
    withFile { file =>
      new VulkanSeenCards(file).lost(ArraySeq(discrete))
      val events = ArrayBuffer[Event]()
      new VulkanSuiteAfterOthers(new VulkanSeenCards(file)).run(None, Args(event => events += event))
      assert(events.collect { case failed: TestFailed => failed.testName } == Seq(s"a test [${discrete.name} is lost]"))
    }
  }

  test("a suite where nothing was seen before does not fail") {
    withFile { file =>
      val events = ArrayBuffer[Event]()
      new VulkanSuiteAfterOthers(new VulkanSeenCards(file)).run(None, Args(event => events += event))
      assert(!events.exists(_.isInstanceOf[TestFailed]))
    }
  }
}


/** not discovered by the build: it takes a parameter */
private final class VulkanSuiteAfterOthers(others: VulkanSeenCards) extends VulkanDeviceSuite {
  override protected def seenCards: VulkanSeenCards = others

  cardTest("a test") { _ => }
}
