package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.glsl.{CoveringProgram, GlslPiece}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

/** @param center in metres from the origin of the frame */
final case class TestSphere(center: Pga3dVector, radius: Float, color: Radiance, metallic: Float, roughness: Float, pad: Pad[12]) derives GpuStruct

final case class TestSpheresPush(views: GpuAddress[GpuView], spheres: GpuAddress[TestSphere], toSun: Pga3dVector, count: Int,
                                 sunLux: Illuminance, pad0: Pad[4], sky: GpuUntypedAddress, pad1: Pad[8]) derives GpuStruct

/** Spheres under an environment and the environment behind them, by a ray for each pixel. */
final class TestSpheres(compiler: ShaderCompiler, environment: Environment)(using VulkanDevice) extends AutoCloseable {
  private val program = new CoveringProgram("spheres", TestSpheres.fragment(environment), compiler)

  /** into each group of the viewpoint */
  def draw(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture, spheres: ArraySeq[TestSphere]): Unit = {
    val written = list.write(spheres.size)(i => spheres(i))
    val sky = environment.write(list, viewpoint)
    val sun = environment.lights(0)
    for (group <- viewpoint.groups) {
      val views = group.write(list, viewpoint.origin, picture)
      list.render(picture.cleared, group.x, group.y, group.width, group.height) { render =>
        program.draw(render)(TestSpheresPush(views, written, sun.towards, spheres.size, sun.illuminance, Pad(), sky, Pad()))
      }
    }
    picture.resolve(list)
  }

  override def close(): Unit = program.close()
}


object TestSpheres {
  private def fragment(environment: Environment): GlslPiece = new GlslPiece("spheres.frag", ArraySeq(GpuStruct[TestSpheresPush]),
    """layout(push_constant) uniform Push { TestSpheresPush push; };
      |layout(location = 0) out vec4 result;
      |
      |// metres along the ray, -1 for a miss
      |float distanceTo(TestSphere sphere, vec3 eye, vec3 direction) {
      |  vec3 toCenter = sphere.center - eye;
      |  float middle = dot(toCenter, direction);
      |  vec3 aside = toCenter - direction * middle;
      |  float inside = sphere.radius * sphere.radius - dot(aside, aside);
      |  return inside < 0.0 ? -1.0 : middle - sqrt(inside);
      |}
      |
      |void main() {
      |  GpuView view = push.views.at[gl_ViewIndex];
      |  vec3 direction = normalize(rayAt(view, gl_FragCoord.xy));
      |  vec3 nits = skyRadiance(push.sky, view.eye, direction, 0.0);
      |  for (int i = 0; i < push.count; i++) {
      |    TestSphere sphere = push.spheres.at[i];
      |    float metres = distanceTo(sphere, view.eye, direction);
      |    if (metres < 0.0) continue;
      |
      |    vec3 place = view.eye + direction * metres;
      |    vec3 normal = normalize(place - sphere.center);
      |    Reflector reflector = reflectorOf(sphere.color, sphere.metallic, 1.0, sphere.roughness, normal, -direction);
      |    vec3 mirrored = skyRadiance(push.sky, place, reflect(direction, normal), max(sphere.roughness, leastRoughness));
      |    nits = reflectedSky(reflector, mirrored, skyIlluminance(push.sky, normal)) + reflectedLight(reflector, push.toSun) * push.sunLux;
      |    nits = throughAir(push.sky, nits, view.eye, place);
      |  }
      |  result = vec4(toFrame(nits, view.scale), 1.0);
      |}
      |""".stripMargin, ViewGlsl.views, ViewGlsl.light, ViewGlsl.brdf, EnvironmentGlsl.throughAir(environment.glsl))
}
