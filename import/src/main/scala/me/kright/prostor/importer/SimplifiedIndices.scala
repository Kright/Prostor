package me.kright.prostor.importer

import me.kright.prostor.model.IndexStream

/** @param error metres, as in `MeshLod` */
final class SimplifiedIndices(val indices: IndexStream, val error: Double)

object SimplifiedIndices {
  given CanEqual[SimplifiedIndices | Null, Null] = CanEqual.derived
}
