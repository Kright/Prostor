package me.kright.prostor.vulkan

import org.lwjgl.system.MemoryUtil.memCopy
import org.lwjgl.system.{Struct, StructBuffer}

import scala.reflect.ClassTag

/** Native structs one after another, filled again and again without allocation: LWJGL makes an object at every look at an element, here
 * they are made once. It grows, [[next]] is not good after the next [[next]]. */
final class StructArray[S <: Struct[S] : ClassTag, B <: StructBuffer[S, B]](allocate: Int => B) extends AutoCloseable {
  private var structs = allocate(StructArray.initialSize)
  private var views = Array.tabulate(StructArray.initialSize)(structs.get(_))
  private var used = 0

  def size: Int = used

  /** the next element; it holds what was written there before */
  def next(): S = {
    if (used == views.length) grow()
    used += 1
    views(used - 1)
  }

  def clear(): Unit = {
    used = 0
  }

  /** those since [[clear]], the same object at every call */
  def filled: B = structs.limit(used)

  override def close(): Unit = structs.free()

  private def grow(): Unit = {
    val larger = allocate(used * 2)
    memCopy(structs.address0(), larger.address0(), used.toLong * structs.sizeof())
    structs.free()
    structs = larger
    views = Array.tabulate(used * 2)(larger.get(_))
  }
}


object StructArray {
  private inline val initialSize = 8
}
