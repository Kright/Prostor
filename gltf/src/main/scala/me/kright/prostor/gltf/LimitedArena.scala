package me.kright.prostor.gltf

import java.lang.foreign.{Arena, MemorySegment}

/** The same arena, but nothing is allocated past the limit. */
final class LimitedArena(val arena: Arena, val limit: ByteLimit) extends Arena {
  override def allocate(byteSize: Long, byteAlignment: Long): MemorySegment = {
    limit.take(byteSize)
    arena.allocate(byteSize, byteAlignment)
  }

  override def scope(): MemorySegment.Scope = arena.scope

  override def close(): Unit = arena.close()
}
