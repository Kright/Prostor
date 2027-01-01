package me.kright.prostor.scenery.green

import me.kright.prostor.model.{Material, MaterialSlot, Mesh, MeshPart, Model, Node}
import me.kright.prostor.scene.{MaterialType, VertexMovement}
import me.kright.prostor.scenery.{GlslConstants, Livery}

import scala.collection.immutable.ArraySeq

/** How all that people have put into the streets is drawn: one material, whose vertices tell the rest. */
object ThingMaterial {
  import ThingFinish.*

  private val numbers =
    s"""const int finishMetal = ${Metal.ordinal}, finishGlass = ${Glass.ordinal}, finishCloth = ${Cloth.ordinal}, finishGloss = ${Gloss.ordinal}, finishLeaves = ${Leaves.ordinal}, finishCar = ${CarPaint.ordinal}, finishBand = ${CarBand.ordinal}, finishHead = ${HeadLight.ordinal};
       |const int firstGlowing = ${LampGlass.ordinal};
       |const float glowNits[${ThingFinish.values.length - LampGlass.ordinal}] = float[](${ThingFinish.values.drop(LampGlass.ordinal).map(_.nits).mkString(", ")});
       |""".stripMargin + GlslConstants.colors("carPaints", CarPaints.colors ++ Livery.values.map(_.body)) + GlslConstants.colors("carBands", CarPaints.colors ++ Livery.values.map(_.band))

  private val movement = VertexMovement(numbers + s"""
    vec3 moved(inout VertexPoint at, ThingOwn own) {
      int finish = int(at.uv.x + 0.5);
      if (finish == finishCar || finish == finishBand) {
        int paint = clamp(int(round((push.places.at[at.object].scale - 1.0) * ${CarPaints.steps}.0)), 0, carPaints.length() - 1);
        at.color.rgb *= finish == finishCar ? carPaints[paint] : carBands[paint];
      }
      if (finish >= firstGlowing && own.glow > 0.0 && push.views.at[gl_ViewIndex].near > 0.0) {
        const float size = 0.08;
        float more = clamp(distance(at.place, push.views.at[gl_ViewIndex].eye) * own.pixelAngle * 0.8 - size, 0.0, ${reach});
        at.uv.y = size * size / ((size + more) * (size + more));
        if (finish == finishHead) {
          // along the street a hundred times as bright as from above or aside
          vec3 toEye = normalize(push.views.at[gl_ViewIndex].eye - at.place);
          vec4 rotor = push.places.at[at.object].rotor;
          float up = dot(toEye, turned(rotor, vec3(0.0, 1.0, 0.0))) / 0.09, ahead = dot(toEye, turned(rotor, vec3(0.0, 0.0, 1.0)));
          float aside = (1.0 - ahead) / 0.08;
          at.uv.y *= 0.01 + 0.99 * exp(-up * up - aside * aside);
        }
        return at.place + at.normal * more;
      }
      return at.place;
    }""", reach = reach, movesShadow = false)

  private inline def reach = 3.0

  val materialType: MaterialType[ThingOwn] = MaterialType("city thing", numbers + """
    Surface surface(SurfacePoint at, MaterialRow row, ThingOwn own) {
      Surface s = standardSurface(at, row);
      int finish = int(at.uv.x + 0.5);
      if (finish == finishCar || finish == finishBand) { s.roughness = 0.16; }
      else if (finish == finishGlass) { s.roughness = 0.04; s.specular = 2.0; }
      else if (finish == finishMetal) { s.roughness = 0.35; s.metallic = 0.8; }
      else if (finish == finishGloss) s.roughness = 0.4;
      else if (finish == finishCloth) { s.roughness = 0.9; s.diffuseTransmission = 0.3; s.diffuseTransmissionColor = vec3(1.0); }
      else if (finish == finishLeaves) { s.roughness = 0.9; s.specular = 0.2; }
      else if (finish >= firstGlowing) {
        s.roughness = 0.15;
        s.emission = s.color * (own.glow * glowNits[finish - firstGlowing] * at.uv.y);
      }
      return s;
    }""", movement) { (slot, _) => ThingOwn(glow = 0, pixelAngle = 0.0006f) }

  val material: Material = Material("things", roughness = 0.85, diffuseRoughness = 0.6, slot = MaterialSlot("city thing", numbers = Map.empty, maps = Map.empty))

  /** @param shade on the ground under it: [[ContactShade]] */
  def model(name: String, mesh: Mesh, shade: MeshPart | Null = null): Model =
    Model(Node(name, parts = ArraySeq(MeshPart(mesh, material.copy(name = name))) ++ Option(shade)))
}
