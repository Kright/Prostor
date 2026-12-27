package me.kright.prostor.model

/**
 * A version of a mesh: a range of its indices.
 *
 * @param error metres in the space of the mesh: how far from the first version this one is seen to be, in place, light and texture
 */
final case class MeshLod(firstIndex: Int, indexCount: Int, error: Double) derives CanEqual
