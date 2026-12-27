package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import org.scalatest.{Args, BeforeAndAfterAll, Status}
import org.scalatest.funsuite.AnyFunSuiteLike

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Tests on every device of the machine, under validation. An instance is made for the class and a device for the class and the card.
 * A message of validation and a resource left open fail the test they happen in, the next test starts clean. Without a device or the
 * validation layer the tests are cancelled; without a card that an earlier suite of the run had they fail. Beside another card llvmpipe is asked only
 * with `PROSTOR_SOFTWARE=1`: it takes more time than the card does, and is for a run now and then. */
trait VulkanDeviceSuite extends AnyFunSuiteLike with BeforeAndAfterAll {
  /** what the tests of the class ask of a device */
  protected def needs: VulkanNeeds = VulkanNeeds()

  /** those of a window's surface */
  protected def instanceExtensions: ArraySeq[String] = ArraySeq.empty

  /** the reason to cancel the tests on this card; null to run them */
  protected def whyCancelled(card: VulkanPhysicalDevice): String | Null = null

  protected def seenCards: VulkanSeenCards = VulkanSeenCards.ofThisRun

  private val scope = new CloseableScope
  private var isEnded = false
  private val devices = mutable.HashMap[VulkanPhysicalDevice, VulkanDevice]()

  protected val vulkan: VulkanInstance | String = {
    try scope(new VulkanInstance(getClass.getSimpleName, VulkanValidation.Core, instanceExtensions)) catch {
      case e: VulkanException => e.getMessage
    }
  }

  private val lostCards: ArraySeq[String] = vulkan match {
    case instance: VulkanInstance => seenCards.lost(VulkanSeenCards.of(instance))
    case why: String if why == VulkanDeviceSuite.noDriver => seenCards.lost(ArraySeq.empty)
    case _: String => ArraySeq.empty[String]
  }

  // the instance is made with the suite, whether its tests run or not
  override val invokeBeforeAllAndAfterAllEvenIfNoTestsAreExpected: Boolean = true

  protected def device(using device: VulkanDevice): VulkanDevice = device

  /** llvmpipe, which draws on the processor: a large picture takes it seconds */
  protected def isSoftware(using VulkanDevice): Boolean = VulkanDeviceSuite.isSoftware(device.physical)

  /** a test "name [card]" for every card */
  protected def cardTest(name: String)(body: VulkanPhysicalDevice => Unit): Unit = {
    lostCards.foreach(card => test(s"$name [$card is lost]") {
      fail(s"$card is lost: suites of this run had it, and the loader of Vulkan does not find it any more. VK_LOADER_DEBUG=error,warn,driver tells why")
    })
    vulkan match {
      case why: String => test(name) { cancel(why) }
      case instance: VulkanInstance if instance.devices.isEmpty => test(name) { cancel("no device of Vulkan on this machine") }
      case instance: VulkanInstance => instance.devices.foreach(card => test(s"$name [$card]") {
        val why = if (VulkanDeviceSuite.isLeftOut(card)) "it draws on the processor: PROSTOR_SOFTWARE=1 asks it too" else whyCancelled(card)
        if (why != null) cancel(why) else body(card)
      })
    }
  }

  protected def deviceTest(name: String)(body: VulkanDevice ?=> Unit): Unit = cardTest(name) { card =>
    val device = devices.getOrElseUpdate(card, scope(new VulkanDevice(card.instance, needs, card)))
    checked(device)(body(using device))
  }

  /** [[deviceTest]] of several displays, but not on the Steam Deck: it has one, and is too weak for more */
  protected def displaysTest(name: String)(body: VulkanDevice ?=> Unit): Unit = deviceTest(name) {
    if (device.physical.name.contains("VANGOGH")) cancel(s"${device.physical} has one display")
    body
  }

  private def checked(device: VulkanDevice)(body: => Unit): Unit = {
    val left = new CloseableScope
    left.onClose(device.instance.messages.throwKept())
    left.onClose {
      val open = device.lifetimes.live
      open.foreach(_.close())
      device.lifetimes.collect()
      if (open.nonEmpty) fail(s"not closed: ${open.map(resource => s"${resource.label} (${resource.shape})").mkString(", ")}", open.head.created)
    }

    left.closeOnFailure(body)
    left.close()
  }

  override def afterAll(): Unit = {
    isEnded = true
    try scope.close() finally super.afterAll()
  }

  override def run(testName: Option[String], args: Args): Status = {
    val status = super.run(testName, args)
    if (!isEnded) {
      scope.close()
      throw new IllegalStateException(s"${getClass.getSimpleName}: its `afterAll` does not call that of `super`, which closes the instance of Vulkan: with one left open the JVM dies at its exit, in the driver")
    }
    status
  }
}


object VulkanDeviceSuite {
  /** the loader has found no driver at all */
  private val noDriver = "vkCreateInstance: VK_ERROR_INCOMPATIBLE_DRIVER"

  private def isSoftware(card: VulkanPhysicalDevice): Boolean = card.driver.startsWith("llvmpipe")

  def isLeftOut(card: VulkanPhysicalDevice): Boolean =
    isSoftware(card) && !"1".equals(System.getenv("PROSTOR_SOFTWARE")) && card.instance.devices.exists(!isSoftware(_))
}
