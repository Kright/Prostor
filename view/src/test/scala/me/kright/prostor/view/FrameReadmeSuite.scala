package me.kright.prostor.view

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.pga3d.geom.{Pga3dEdge, Pga3dRectangle, Pga3dViewWindow}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

final case class Point(metres: IVec3, pad0: Pad[4], inside: Pga3dVector, pad1: Pad[4]) derives GpuStruct

final case class PointsPush(views: GpuAddress[GpuView], points: GpuAddress[Point]) derives GpuStruct

/** The examples of `view/README.md`; those of displays and lines are compiled only, `DisplaysSuite` and `LinesSuite` run the like. */
class FrameReadmeSuite extends VulkanGlslSuite {
  private val vertexText =
    """const vec2 corners[3] = vec2[](vec2(-0.01, -0.01), vec2(0.01, -0.01), vec2(0.0, 0.01));
      |void main() {
      |  GpuView view = push.views.at[gl_ViewIndex];
      |  Point point = push.points.at[gl_VertexIndex / 3];
      |  gl_Position = view.clip * vec4(nearOrigin(point.metres, point.inside, view.origin), 1.0);
      |  gl_Position.xy += corners[gl_VertexIndex % 3] * gl_Position.w;
      |}""".stripMargin
  private val fragmentText =
    """layout(location = 0) out vec4 color;
      |void main() { color = vec4(toFrame(vec3(2000.0), push.views.at[gl_ViewIndex].scale), 1.0); }""".stripMargin

  deviceTest("a pass of one's own over an HDR picture: points at their places in the world, 2000 cd/m2 each") {
    withScope { scope =>
      val cameraPose = Pga3dTranslator.addVector(Pga3dVector(1e5 + 0.3, 2, -1e5)).toMotor
      val places = ArraySeq.tabulate(40)(i => cameraPose.sandwich(Pga3dPoint(3 * Math.cos(i * 0.5), 2 * Math.sin(i * 0.5), 6 + i * 0.5)).toPointUnsafe)
      val points = scope(new VulkanBuffer[Point]("points", places.size))
      device.uploads.write(points.all)(i => Point(places(i).wholeMetres, Pad(), places(i).insideMetre, Pad()))
      val frames = scope(new VulkanFrames())

      val picture = scope(new HdrPicture("main", width = 1280, height = 800))
      val camera = Camera(cameraPose, fovY = 1.0, aspect = 1280.0 / 800)
      val viewpoint = Viewpoint(camera, picture)
      val common = new GlslPiece("points", ArraySeq(GpuStruct[PointsPush]), "layout(push_constant) uniform Push { PointsPush push; };",
        ViewGlsl.views, ViewGlsl.places, ViewGlsl.light)
      val program = scope(new VulkanProgram("points", ArraySeq(
        new GlslPiece("points.vert", ArraySeq.empty, vertexText, common).compile(glsl, VulkanShaderStage.Vertex),
        new GlslPiece("points.frag", ArraySeq.empty, fragmentText, common).compile(glsl, VulkanShaderStage.Fragment))))
      val pipeline = program.pipeline(VulkanPipelineState(), picture.cleared)

      picture.exposure = Exposure.ofEv100(11)
      frames.await()
      frames.frame { list =>
        val views = viewpoint.groups(0).write(list, viewpoint.origin, picture)
        list.render(picture.cleared) { render =>
          render.bind(pipeline)
          render.push(PointsPush(views, points.address))
          render.draw(vertices = 3 * points.count)
        }
        picture.resolve(list)
      }

      val seen = HdrTestPixels.of(picture).save("points")
      for (place <- places) {
        val expected = TestCameras.pictured(camera, place)
        val nits = seen.nits((expected.x * 1280).toInt, (expected.y * 800).toInt)
        assert(Math.abs(nits.r / 2000 - 1) < 1e-3 && nits.g == nits.r && nits.b == nits.r, s"$place: $nits")
      }
      assert(seen.nits(0, 0) == Radiance(0, 0, 0))
    }
  }

  private def lookAround(car: Pga3dMotor, headInCar: Pga3dPoint, monitors: ArraySeq[Pga3dRectangle], glass: Pga3dRectangle, eye: Pga3dPoint): Unit = {
    val cockpit = Displays(monitors, headInCar).viewpoint(car, DisplayArea.row(monitors.map(_ => (2560, 1440))))
    val mirrored = Camera.through(glass.copy(halfRight = -glass.halfRight), eye = glass.normalizedPlane.sandwich(eye).toPoint)
      .copy(near = eye v glass.normalizedPlane)
  }

  private def eyeOf(pose: Pga3dMotor, left: Double, right: Double, bottom: Double, top: Double): Unit = {
    val eyeCamera = Camera(pose.origin, forward = -pose.axisZ, up = pose.axisY, Pga3dViewWindow.fromAngles(left, right, bottom, top))
  }

  private def drawLines(scope: CloseableScope, list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture, contact: Pga3dPoint, force: Pga3dVector,
                        edges: FlatArray[Pga3dEdge])(using VulkanDevice): Unit = {
    val lines = scope(new Lines(glsl))
    lines.add(contact, contact + force * 0.001, LineColor.red)
    edges.foreach(edge => lines.add(edge.a, edge.b, LineColor.green, width = 1))
    lines.draw(list, viewpoint, picture)
    lines.clear()
  }
}
