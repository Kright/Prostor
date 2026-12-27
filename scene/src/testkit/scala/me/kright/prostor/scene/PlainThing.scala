package me.kright.prostor.scene

import me.kright.prostor.model.Placement

/** what [[PlainDraws]] draws by a draw of its own */
final case class PlainThing(mesh: PooledMesh, material: SceneMaterial, at: Placement = Placement.id, emission: Double = 1, lod: Int = 0) {
  val bucket: DrawBucket = DrawBucket.of(mesh, material)
}
