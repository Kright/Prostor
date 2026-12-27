package me.kright.prostor.model

import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dSphere}

import scala.collection.immutable.ArraySeq

/** What a mesh with its coarse versions alone does not know of itself.
 *
 * @param errors   of the versions that are not there, from the finest one
 * @param box      of the whole mesh, as all that follows
 * @param seenArea as [[SeenArea.of]] finds it */
final case class MissingVersions(errors: ArraySeq[Double], box: Pga3dAABB, sphere: Pga3dSphere, seenArea: SeenArea) {
  require(errors.nonEmpty && errors(0) == 0.0 && errors.indices.drop(1).forall(i => errors(i) >= errors(i - 1) && errors(i).isFinite),
    s"versions that are not there have the errors ${errors.mkString(", ")}: from 0 on, each at least that of the one before")
}

object MissingVersions {
  given CanEqual[MissingVersions | Null, Null] = CanEqual.derived
}
