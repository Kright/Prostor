package me.kright.prostor.importer

import me.kright.gametools.util.CloseableScope

import java.lang.foreign.Arena

/** Arenas that one job opens and another closes. After a failure there is no other: those are closed with this. */
private final class ScratchArenas extends AutoCloseable {
  private val scope = CloseableScope()

  def open(): Arena = synchronized {
    scope(Arena.ofShared())
  }

  def close(arena: Arena): Unit = {
    synchronized {
      scope.detach(arena)
    }
    arena.close()
  }

  def close(): Unit = synchronized {
    scope.close()
  }
}
