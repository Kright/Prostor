package me.kright.prostor.scenefile

/** as a person writes it */
object TestYard {
  val lines: Vector[String] = Vector(
    """{"layout":1}""",
    """{"sky":{"latitude":0.97,"day":172,"hour":17}}""",
    """{"model":"post","file":"props/post.glb","lamps":[{"node":"lantern","candela":4000,"kelvin":2700,"outer":1.3}]}""",
    """{"model":"red car","file":"props/car.glb","materials":{"paint":{"color":[0.6,0.02,0.02]}}}""",
    """{"thing":"car-7m2q","model":"red car","at":[3,0,-4.25],"yaw":-0.6,"group":"yard"}""",
    """{"thing":"post-k3f9","model":"post","at":[12.5,0,-3],"yaw":1.5708,"group":"yard/lights"}""",
    """{"thing":"slab","box":[40,0.2,40],"material":{"color":[0.3,0.3,0.28],"roughness":0.9},"at":[0,-0.2,0]}""",
    """{"thing":"start-2x7q","at":[0,0,18],"own":{"kind":"start"}}""")

  val text: String = lines.mkString("", "\n", "\n")

  /** with more lines after the first */
  def and(more: String*): String = (lines ++ more).mkString("\n")
}
