package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.LinearColor

/** a point of a surface as its material makes it, in doubles; `normal` is a unit vector on the side that is seen */
final case class SeenSurface(normal: Pga3dVector,
                             color: LinearColor = LinearColor.white,
                             metallic: Double = 0,
                             roughness: Double = 0.5,
                             diffuseRoughness: Double = 0,
                             specular: Double = 1,
                             diffuseTransmission: Double = 0,
                             diffuseTransmissionColor: LinearColor = LinearColor.white,
                             occlusion: Double = 1,
                             emission: LinearColor = LinearColor.black,
                             transmission: Double = 0,
                             opacity: Double = 1)
