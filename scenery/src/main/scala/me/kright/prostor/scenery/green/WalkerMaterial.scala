package me.kright.prostor.scenery.green

import me.kright.prostor.model.*
import me.kright.prostor.scene.{MaterialType, VertexMovement}
import me.kright.prostor.scenery.GlslConstants

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** How a [[WalkerShape]] is drawn. Where one is in its stride and what one wears is told by the scale of a stand, so one model serves all: [[scaleOf]]. */
object WalkerMaterial {
  private inline val phases = 64
  private inline val steps = 16384

  private val coats = ArraySeq(LinearColor(0.02, 0.022, 0.03), LinearColor(0.35, 0.33, 0.3), LinearColor(0.03, 0.05, 0.12), LinearColor(0.25, 0.03, 0.03), LinearColor(0.09, 0.1, 0.06), LinearColor(0.5, 0.48, 0.45), LinearColor(0.05, 0.16, 0.25), LinearColor(0.3, 0.2, 0.09),
    LinearColor(0.012, 0.012, 0.014), LinearColor(0.16, 0.16, 0.17), LinearColor(0.45, 0.24, 0.05), LinearColor(0.1, 0.02, 0.06), LinearColor(0.55, 0.55, 0.55), LinearColor(0.03, 0.12, 0.08), LinearColor(0.3, 0.12, 0.14), LinearColor(0.06, 0.07, 0.09))
  private val trousers = ArraySeq(LinearColor(0.02, 0.03, 0.06), LinearColor(0.012, 0.012, 0.014), LinearColor(0.05, 0.075, 0.13), LinearColor(0.17, 0.14, 0.09), LinearColor(0.03, 0.03, 0.033), LinearColor(0.025, 0.035, 0.07), LinearColor(0.09, 0.09, 0.1))

  /** @param stride of a stride of two steps what is done, 0 to 1; below 0 for who stands
   * @param clothes a number from 0 to 15 */
  def scaleOf(stride: Double, clothes: Int): Double =
    1 + (clothes * phases + (if (stride < 0) 0 else 1 + (stride * (phases - 1)).toInt)).toDouble / steps

  private val movement = VertexMovement(GlslConstants.colors("coats", coats) + GlslConstants.colors("trousers", trousers) + s"""
    vec3 aroundAxis(vec3 v, vec3 axis, float angle) { return v * cos(angle) + cross(axis, v) * sin(angle) + axis * dot(axis, v) * (1.0 - cos(angle)); }

    vec3 moved(inout VertexPoint at, WalkerOwn own) {
      ObjectPlace stand = push.places.at[at.object];
      int told = int(round((stand.scale - 1.0) * $steps.0));
      int clothes = told / $phases;
      int paint = int(at.uv.x + 0.5), limb = int(at.uv.y + 0.5);
      if (paint == ${WalkerPaint.Coat.ordinal}) at.color.rgb *= coats[clothes & 15];
      else if (paint == ${WalkerPaint.Trousers.ordinal}) at.color.rgb *= trousers[(clothes * 5) % ${trousers.length}];
      int phase = told % $phases;
      if (phase == 0) return at.place;

      float angle = 6.2831853 * float(phase - 1) / ${phases - 1}.0;
      vec3 up = turned(stand.rotor, vec3(0.0, 1.0, 0.0));
      vec3 foot = nearOrigin(stand.metres, stand.inside, at.origin);
      float tall = own.height / 1.78;
      if (limb != ${WalkerLimb.Body.ordinal}) {
        bool isLeg = limb <= ${WalkerLimb.RightLeg.ordinal};
        vec3 right = turned(stand.rotor, vec3(1.0, 0.0, 0.0));
        // the arm goes with the leg of the other side
        float ownAngle = limb == ${WalkerLimb.LeftLeg.ordinal} || limb == ${WalkerLimb.RightArm.ordinal} ? angle : angle + 3.1415927;
        float swing = -sin(ownAngle) * own.swing * (isLeg ? 1.0 : 0.8);
        vec3 pivot = foot + up * (isLeg ? 0.88 : 1.42) * tall;
        vec3 off = at.place - pivot;
        // of a leg that comes forward the knee is bent
        vec3 knee = -up * 0.42 * tall;
        if (isLeg && dot(off - knee, up) < 0.0) {
          float bend = 0.9 * max(0.0, cos(ownAngle));
          off = knee + aroundAxis(off - knee, right, bend);
          at.normal = aroundAxis(at.normal, right, bend);
        }
        at.place = pivot + aroundAxis(off, right, swing);
        at.normal = aroundAxis(at.normal, right, swing);
      }
      return at.place - up * 0.035 * tall * abs(sin(angle));
    }""", reach = 0.8)

  val materialType: MaterialType[WalkerOwn] = MaterialType("city walker", "Surface surface(SurfacePoint at, MaterialRow row, WalkerOwn own) { return standardSurface(at, row); }", movement) { (slot, _) =>
    WalkerOwn(height = slot.numbers("height").toFloat, swing = 0.42f)
  }

  def model(shape: WalkerShape, mesh: Mesh)(using Arena): Model =
    Model(Node(shape.toString, parts = ArraySeq(
      MeshPart(mesh, Material(shape.toString, roughness = 0.85, diffuseRoughness = 0.5, slot = MaterialSlot("city walker", numbers = Map("height" -> shape.height), maps = Map.empty))),
      ContactShade(halfX = 0.17, halfZ = 0.17, darkest = 0.8).part)))
}
