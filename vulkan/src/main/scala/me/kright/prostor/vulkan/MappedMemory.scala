package me.kright.prostor.vulkan

import java.lang.foreign.{Arena, MemorySegment}

/** Memory mapped by VMA together with its block, so there is nothing to unmap. After the close [[segment]] throws, at no cost.
 *
 * @param isGuarded whether a segment that somebody has kept throws too, where otherwise it reads and writes what lies there now, or kills the JVM. Its close
 *                  then waits for every thread of the JVM: 15 to 40 ms, and up to 290, beside those that prepare meshes */
final class MappedMemory(address: Long, bytes: Long, isGuarded: Boolean) extends AutoCloseable {
  private val guard: Arena | Null = if (isGuarded) Arena.ofShared() else null
  private var memory: MemorySegment | Null = MemorySegment.ofAddress(address).reinterpret(bytes, if (guard == null) Arena.global() else guard, null)

  def segment: MemorySegment = {
    val open = memory
    if (open == null) throw new IllegalStateException("this memory was closed, and is not mapped any more")
    open
  }

  override def close(): Unit = {
    memory = null
    if (guard != null) guard.close()
  }
}
