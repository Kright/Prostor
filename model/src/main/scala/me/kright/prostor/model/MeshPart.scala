package me.kright.prostor.model

/** @param limits for an import */
final class MeshPart(val mesh: Mesh, val material: Material, val use: MeshUse = MeshUse.Drawn, val limits: LodLimits = LodLimits.none)
