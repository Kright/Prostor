package me.kright.prostor.examples

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.*
import me.kright.prostor.glsl.{CoveringProgram, GlslPiece}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

/** A pass of one's own: spheres in the light of an environment and the sky behind them, by a ray for each pixel. */
final class SpherePass(glsl: ShaderCompiler, environment: Environment)(using VulkanDevice) extends AutoCloseable {
  private val program = new CoveringProgram("spheres", SpherePass.fragment(environment), glsl)

  def draw(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture, spheres: ArraySeq[Sphere]): Unit = {
    val records = list.write(spheres.size)(i => spheres(i).record)
    val sky = environment.write(list, viewpoint)
    val sun = environment.lights(0)
    for (group <- viewpoint.groups) {
      val views = group.write(list, viewpoint.origin, picture)
      list.render(picture.kept, group.x, group.y, group.width, group.height) { render =>
        program.draw(render)(SpherePush(views, records, sun.towards, spheres.size, sun.illuminance, Pad(), sky, Pad()))
      }
    }
  }

  override def close(): Unit = program.close()
}


object SpherePass {
  private def fragment(environment: Environment): GlslPiece = new GlslPiece("spheres.frag", ArraySeq(GpuStruct[SpherePush]),
    """layout(push_constant) uniform Push { SpherePush push; };
      |layout(location = 0) out vec4 result;
      |
      |// metres along the ray, -1 for a miss
      |float distanceTo(vec3 center, float radius, vec3 eye, vec3 direction) {
      |  float middle = dot(center - eye, direction);
      |  vec3 aside = center - eye - direction * middle;
      |  float inside = radius * radius - dot(aside, aside);
      |  return inside < 0.0 ? -1.0 : middle - sqrt(inside);
      |}
      |
      |void main() {
      |  GpuView view = push.views.at[gl_ViewIndex];
      |  vec3 ray = rayAt(view, gl_FragCoord.xy);
      |  vec3 direction = normalize(ray);
      |  vec3 nits = skyBehind(push.sky, view.eye, direction);
      |  float nearest = 1e30;
      |  for (int i = 0; i < push.count; i++) {
      |    SphereRecord sphere = push.spheres.at[i];
      |    vec3 center = nearOrigin(sphere.metres, sphere.inside, view.origin);
      |    float metres = distanceTo(center, sphere.radius, view.eye, direction);
      |    if (metres < 0.0 || metres > nearest) continue;
      |
      |    nearest = metres;
      |    vec3 place = view.eye + direction * metres;
      |    vec3 normal = normalize(place - center);
      |    Reflector reflector = reflectorOf(sphere.color, sphere.metallic, 1.0, sphere.roughness, normal, -direction);
      |    vec3 mirrored = skyRadiance(push.sky, place, reflect(direction, normal), max(sphere.roughness, leastRoughness));
      |    nits = reflectedSky(reflector, mirrored, skyIlluminance(push.sky, normal)) + reflectedLight(reflector, push.toSun) * push.sunLux;
      |    nits = throughAir(push.sky, nits, view.eye, place);
      |  }
      |  // the ray is one metre along the axis
      |  gl_FragDepth = nearest < 1e30 ? min(view.near * length(ray) / nearest, 1.0) : 0.0;
      |  result = vec4(toFrame(nits, view.scale), 1.0);
      |}
      |""".stripMargin, ViewGlsl.views, ViewGlsl.places, ViewGlsl.light, ViewGlsl.brdf, EnvironmentGlsl.throughAir(environment.glsl))
}


final case class SpherePush(views: GpuAddress[GpuView], spheres: GpuAddress[SphereRecord], toSun: Pga3dVector, count: Int,
                            sunLux: Illuminance, pad0: Pad[4], sky: GpuUntypedAddress, pad1: Pad[8]) derives GpuStruct
