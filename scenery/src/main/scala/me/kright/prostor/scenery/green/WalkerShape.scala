package me.kright.prostor.scenery.green

import me.kright.prostor.importer.ModelSource
import me.kright.prostor.model.{LinearColor, Mesh}

import java.lang.foreign.Arena

/** Who walks, to be seen from some thirty metres: upright, looking along +z. [[WalkerMaterial]] moves the legs and the arms and gives the clothes a colour. */
enum WalkerShape(val height: Double) derives CanEqual {
  case Man extends WalkerShape(1.78)
  case Woman extends WalkerShape(1.66)
  case Child extends WalkerShape(1.2)

  val source: ModelSource = ModelSource(s"prostor-city/walker/$this", version = 5)(_ => WalkerMaterial.model(this, Mesh.ofVersions(toString, mesh(sides = 8) -> 0.0, mesh(sides = 4) -> 0.02)))

  private def mesh(sides: Int)(using Arena): Mesh = {
    import WalkerPaint.*
    import WalkerLimb.*
    val shape = new RingShape(sides, scale = height / 1.78)
    val white = LinearColor.white
    val skin = LinearColor(0.42, 0.24, 0.16)
    val aside = if (this == Woman) 0.158 else 0.182
    val hair = if (this == Woman) LinearColor(0.09, 0.045, 0.02) else LinearColor(0.03, 0.02, 0.013)

    if (this == Woman) shape.add(Coat, Body, white, 0, 0, (0.56, 0.2, 0.19), (0.95, 0.165, 0.12), (1.12, 0.125, 0.09), (1.36, 0.165, 0.11), (1.43, 0.15, 0.09), (1.47, 0.09, 0.07), (1.5, 0.05, 0.05))
    else shape.add(Coat, Body, white, 0, 0, (0.84, 0.165, 0.115), (1.1, 0.155, 0.105), (1.36, 0.19, 0.12), (1.44, 0.175, 0.095), (1.485, 0.105, 0.075), (1.52, 0.06, 0.06))
    for ((side, leg, arm) <- Array((1.0, LeftLeg, LeftArm), (-1.0, RightLeg, RightArm))) {
      shape.add(Trousers, leg, white, side * 0.09, 0, (0.07, 0.05, 0.055), (0.3, 0.056, 0.062), (0.48, 0.062, 0.068), (0.66, 0.075, 0.085), (0.88, 0.085, 0.1))
      shape.add(Fixed, leg, LinearColor(0.02, 0.018, 0.016), side * 0.09, 0.045, (0, 0.05, 0.135), (0.09, 0.042, 0.09))
      shape.add(Coat, arm, LinearColor(0.93, 0.93, 0.93), side * aside, 0, (0.87, 0.036, 0.04), (1.14, 0.043, 0.05), (1.34, 0.046, 0.056), (1.41, 0.034, 0.045), (1.44, 0.014, 0.02))
      shape.add(Fixed, arm, skin, side * aside, 0.01, (0.77, 0.022, 0.035), (0.87, 0.028, 0.034))
    }
    shape.add(Fixed, Body, skin, 0, 0.01, (1.48, 0.05, 0.05), (1.56, 0.055, 0.07), (1.64, 0.075, 0.09), (1.7, 0.076, 0.09))
    if (this == Woman) shape.add(Fixed, Body, hair, 0, -0.02, (1.44, 0.06, 0.05), (1.6, 0.088, 0.085), (1.71, 0.09, 0.1), (1.77, 0.05, 0.06))
    else shape.add(Fixed, Body, hair, 0, -0.012, (1.63, 0.08, 0.085), (1.71, 0.086, 0.1), (1.77, 0.05, 0.06))
    shape.mesh(this.toString)
  }
}
