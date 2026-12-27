package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.glsl.{GlslReplacement, ReplacingCompiler}
import me.kright.prostor.model.{LinearColor, Node, Placement}
import me.kright.prostor.scene.SceneSuite
import me.kright.prostor.vulkan.VulkanDevice

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

class LightReplacementsSuite extends SceneSuite {
  private val pieces = (LightGlsl.surfaces +: LightGlsl.shaders(TestNight.clear.glsl)).flatMap(_.pieces)

  private def textOf(name: String): String = pieces.find(_.name == name).get.text

  /** the function of a piece gives a half of what it did */
  private def halved(piece: String, function: String, result: String, parameters: String, arguments: String): GlslReplacement = {
    new GlslReplacement(piece, s"#define $function engine_$function\n${textOf(piece)}\n#undef $function\n$result $function($parameters) { return 0.5 * engine_$function($arguments); }\n")
  }

  /** a post in the sun and in the light of a lamp, and a lamp that is a point from here */
  private def picture(replacements: GlslReplacement*)(using VulkanDevice): ArraySeq[Double] = Using.resource(Arena.ofShared()) { arena =>
    given Arena = arena
    val compiler = new ReplacingCompiler(glsl, replacements.to(ArraySeq))
    val sun = new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.9), lux = 5)))
    Using.resource(new LitFloor(compiler, sun)) { floor =>
      def add(name: String, half: Double, height: Double, emission: LinearColor, place: Placement) = {
        val part = floor.box(name, Pga3dPoint(-half, -half, -half), Pga3dPoint(half, height, half), emission)
        floor.add(Node(name, Placement.id, ArraySeq(part), ArraySeq.empty), place)
      }

      add("post", half = 0.3, height = 2, LinearColor.black, Placement.at(0, 0, 0))
      floor.lights.add(Lamp(Beam.point(500), LampColor.white, reach = 30), LitFloor.above(3, 1))
      floor.lights.add(Lamp(Beam.point(100), LampColor.white, reach = 1), add("lens", half = 0.04, height = 0.04, LinearColor.white, LitFloor.upwards(-6, -6)))
      floor.frames(2)
      assert(compiler.unused.isEmpty)
      val metres = ArraySeq.tabulate(80)(i => 0.25 * i - 9.9)
      floor.nits(-6, -6, y = 1) +: (for (x <- metres; z <- metres) yield floor.nits(x, z))
    }
  }

  deviceTest("each text that the README offers to replace changes the light; a copy of the engine's does not") {
    val before = picture()
    for (name <- ArraySeq("shadow_filter", "sun_shadow", "lamp_light", "candela", "point_light")) {
      assert(picture(new GlslReplacement(name, textOf(name))).sameElements(before), name)
    }
    for (own <- ArraySeq(
      halved("shadow_filter", "litShare", "float", "ShadowSampling sampling, ShadowPlace place", "sampling, place"),
      halved("sun_shadow", "sunShare", "float", "uvec2 light, int number, vec3 place, vec3 triangle", "light, number, place, triangle"),
      halved("lamp_light", "lampLight", "vec3", "uvec2 light, Reflector r, vec3 place, vec3 triangle, vec3 pixelX, vec3 pixelY", "light, r, place, triangle, pixelX, pixelY"),
      halved("candela", "candela", "vec3", "LampRow lamp, vec3 way, float width", "lamp, way, width"),
      halved("point_light", "pointLight", "vec3", "vec3 nits, vec2 fromMiddle", "nits, fromMiddle"))) {
      assert(!picture(own).sameElements(before), own.name)
    }
  }
}
