package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatDoubleSerializer
import me.kright.gametools.pga3d.geom.Pga3dSphere

/** Where a thing that moves was and is; equal if it has turned, or changed its shape. */
final case class CasterMove(before: Pga3dSphere, after: Pga3dSphere) derives FlatDoubleSerializer, CanEqual
