package me.kright.prostor.vulkan

/** runs at once; [[join]] throws what the body has thrown */
final class VulkanTestThread(name: String)(body: => Unit) {
  @volatile private var failure: Throwable | Null = null

  val thread = new Thread(() => try body catch { case e: Throwable => failure = e }, name)
  thread.start()

  def join(): Unit = {
    thread.join()
    val thrown = failure
    if (thrown != null) throw thrown
  }
}
