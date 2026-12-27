package me.kright.prostor.scene

/** How many of each the buffers of a scene have room for at first. All of them grow; a program that knows its sizes spares itself the
 * copies, and the old buffers beside the new ones for a frame or two.
 *
 * @param indexWords of four bytes: an index of 32 bits, two of 16, a colour
 * @param meshlets of things that one set of views sees and that go by pieces; it stays what it is, and things past it are drawn whole */
final case class SceneSizes(vertices: Int = 1 << 18,
                            indexWords: Int = 3 << 18,
                            versions: Int = 1 << 12,
                            materials: Int = 1 << 10,
                            objects: Int = 1 << 14,
                            meshlets: Int = 1 << 18)


object SceneSizes {
  /** by `docs/meshlets.md`, Measured */
  inline val leastMeshlets = 16
}
