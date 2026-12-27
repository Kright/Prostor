package me.kright.prostor.scene

import me.kright.prostor.model.{Material, Mesh}

/** a sphere of radius 1, placed and drawn, and what its surface is where it is seen */
final case class LitSphere(name: String, mesh: Mesh, material: Material, expected: SpherePoint => SeenSurface, scale: Double = 1, emission: Double = 1)
