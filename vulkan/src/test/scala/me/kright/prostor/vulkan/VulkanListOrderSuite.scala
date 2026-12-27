package me.kright.prostor.vulkan

class VulkanListOrderSuite extends VulkanDeviceSuite {
  private def lists(order: VulkanListOrder, labels: String*)(using VulkanDevice): Seq[VulkanCommandList] =
    labels.map(label => device.queue.record(label)(order.next(_)))

  private def refusal(lists: VulkanCommandList*)(using VulkanDevice): String =
    intercept[IllegalStateException](device.queue.submit(lists*)).getMessage

  deviceTest("lists go to the GPU in their order, by one submit or by several, whatever goes between them") {
    val order = new VulkanListOrder
    val Seq(a, b, c, d) = lists(order, "a", "b", "c", "d"): @unchecked
    val stranger = device.queue.record("stranger")(_ => ())
    device.queue.submit(a)
    device.queue.submit(b, stranger, c)
    device.queue.submit(d).await()
    device.queue.run("e")(order.next(_)).await()
  }

  deviceTest("a list submitted before one it counts on is refused by name, nothing is sent, and the right order is taken after that") {
    val order = new VulkanListOrder
    val Seq(a, b, c) = lists(order, "a", "b", "c"): @unchecked
    val before = device.queue.timeline.last
    assert(refusal(b) == "the list \"b\" counts on the list \"a\", which is not submitted before it")
    assert(refusal(b, a) == "the list \"b\" counts on the list \"a\", which is not submitted before it")
    assert(refusal(a, c) == "the list \"c\" counts on the list \"b\", which is not submitted before it")
    assert(device.queue.timeline.last == before)
    device.queue.submit(a, b, c).await()
  }

  deviceTest("a list that counted on one given up is refused, one that came after that is not") {
    val order = new VulkanListOrder
    val Seq(a, b, c) = lists(order, "a", "b", "c"): @unchecked
    b.close()
    val Seq(d) = lists(order, "d"): @unchecked
    device.queue.submit(a)
    assert(refusal(c) == "the list \"c\" counts on the list \"b\", which was given up: it is to be given up too")
    assert(refusal(d) == "the list \"d\" counts on the list \"c\", which is not submitted before it")
    c.close()
    assert(refusal(d) == "the list \"d\" counts on the list \"c\", which was given up: it is to be given up too")
    d.close()
    device.queue.run("e")(order.next(_)).await()
  }

  deviceTest("two lists that would count on each other are refused") {
    val order = new VulkanListOrder
    val a = device.queue.begin("a")
    order.next(a)
    order.next(a)
    val b = device.queue.begin("b")
    order.next(b)
    assert(intercept[IllegalStateException](order.next(a)).getMessage == "the list \"a\" comes after the list \"b\", which counts on it already")
    a.close()
    b.close()
  }
}
