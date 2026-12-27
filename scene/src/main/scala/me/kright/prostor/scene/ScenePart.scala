package me.kright.prostor.scene

import me.kright.prostor.model.SeenArea
import me.kright.prostor.scene.gpu.ObjectBounds

/** A drawn part of a node: `node.objectCount` objects of one mesh and one material. Its fields belong to the [[ObjectTable]].
 *
 * @param glowing how much of it glows, 0 if the material of its model does not
 * @param mirror  its glass in the node, bent as the mesh is, null if it is none */
final class ScenePart private[scene](val node: SceneNode, val model: SceneModel, val mesh: PooledMesh, val material: SceneMaterial,
                                       private[scene] val glowing: SeenArea, private[scene] val mirror: MirrorShape | Null) {
  /** of its objects, which follow one another; -1 when they are in no table */
  private[scene] var firstSlot = -1
  private[scene] var bucket = 0
  /** of [[ObjectBounds]] */
  private[scene] var chain = 0

  /** of each object, as its bucket has counted them */
  private[scene] var mostBatches = 0

  /** in the [[PartList]] of what is blended */
  private[scene] var placeInList = -1

  /** a factor on that of the material, see [[Scene.emit]] */
  private[scene] var emission = 1f
  /** of its first stand, see [[ObjectExtra]] */
  private[scene] var lens = -1

  /** which of its glasses have a picture by a camera, null if it is no mirror */
  private[scene] val byCamera: java.util.BitSet | Null = if (mirror == null) null else new java.util.BitSet

  /** some map of shadows may have it; blended things let all light through, a marking lies on what casts for it */
  private[scene] def casts: Boolean = {
    (ObjectBounds.seenIn.of(chain) & ViewKind.Shadow.bit) != 0 && MaterialCoverage.of(material.value).isSolid
  }

  def isPlaced: Boolean = firstSlot >= 0

  /** its material emits, so it may be a [[Scene.lens]] */
  def glows: Boolean = glowing != SeenArea.none
}
