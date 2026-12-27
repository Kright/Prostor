package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestRecords.scope
import org.scalatest.funsuite.AnyFunSuite

class VulkanNodesSuite extends AnyFunSuite {
  private def frame(): VulkanRecord = {
    val record = new VulkanRecord(stamps = null)
    scope(record, "left", gpuNs = 30) {
      scope(record, "shadows", gpuNs = 10)(())
      scope(record, "shadows", gpuNs = 5)(())
    }
    scope(record, "right", gpuNs = 7) {
      scope(record, "shadows", gpuNs = 1)(())
    }
    record
  }

  private def all(node: VulkanNode): Seq[VulkanNode] = node.children.toSeq.flatMap(child => child +: all(child))

  test("rows of one label are one node under one parent, and different nodes under different ones") {
    val nodes = new VulkanNodes
    nodes.add(frame())
    assert(all(nodes.root).map(_.path) == Seq("left", "left/shadows", "right", "right/shadows"))
    assert(all(nodes.root).map(_.rowCount) == Seq(1, 2, 1, 1))
    assert(all(nodes.root).map(_.gpuNs) == Seq(30, 15, 7, 1))
  }

  test("records add up until the reset, which keeps the nodes") {
    val nodes = new VulkanNodes
    val records = Seq.fill(3)(frame())
    records.foreach(nodes.add)
    val before = all(nodes.root)
    assert(before.map(_.rowCount) == Seq(3, 6, 3, 3) && before.map(_.gpuNs) == Seq(90, 45, 21, 3))
    assert(before.head.cpuNs == records.map(_.cpuNsOf(0)).sum)

    nodes.reset()
    assert(before.forall(node => node.rowCount == 0 && node.cpuNs == 0 && node.gpuNs == 0))
    nodes.add(frame())
    assert(all(nodes.root).zip(before).forall(_ eq _) && before.map(_.gpuNs) == Seq(30, 15, 7, 1))
  }

  test("copied bytes are added up for the rows of a node, without those inside") {
    val nodes = new VulkanNodes
    val record = new VulkanRecord(stamps = null)
    scope(record, "outer", gpuNs = 1) {
      record.copied(0, 1000)
      for (bytes <- Seq(30, 4)) scope(record, "inner", gpuNs = 1)(record.copied(record.rowCount - 1, bytes))
    }
    for (_ <- 0 until 2) nodes.add(record)
    val outer = nodes.root.children.head
    assert(outer.bytes == 2000 && outer.children.map(_.bytes) == Seq(68) && nodes.root.bytes == 0)
    nodes.reset()
    assert(outer.bytes == 0 && outer.children.head.bytes == 0)
  }

  test("a time that is not known makes the sum of its node unknown, until the reset") {
    val nodes = new VulkanNodes
    val record = new VulkanRecord(stamps = null)
    for (gpuNs <- Seq(5L, VulkanRecord.unknown, 5L)) scope(record, "pass", gpuNs)(())
    nodes.add(record)
    val pass = nodes.root.children.head
    assert(pass.gpuNs == VulkanRecord.unknown && pass.cpuNs >= 0 && pass.rowCount == 3)
    nodes.reset()
    assert(pass.gpuNs == 0)
  }

  test("a record longer than any before it") {
    val nodes = new VulkanNodes
    nodes.add(frame())
    val record = new VulkanRecord(stamps = null)
    scope(record, "outer", gpuNs = 1000) {
      for (i <- 0 until 100) scope(record, s"inner ${i % 3}", gpuNs = i)(())
    }
    nodes.add(record)
    assert(nodes.root.children.last.children.map(_.gpuNs).sum == (0 until 100).sum)
  }
}
