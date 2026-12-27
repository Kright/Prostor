package me.kright.prostor.scene

import me.kright.gametools.pga3d.geom.Pga3dConvexVolume
import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dPoint, Pga3dRotor, Pga3dVector}
import me.kright.prostor.glsl.PackedBits
import me.kright.prostor.view.{GlslDeviceSuite, TestCameras}
import me.kright.prostor.model.{ColorStream, LinearColor, PositionStream, SurfaceStream}
import me.kright.prostor.scene.cull.DrawnObject
import me.kright.prostor.scene.gpu.{LodRange, ObjectBounds, ObjectExtra, ObjectLod, ObjectPlace}
import me.kright.prostor.vulkan.struct.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

final case class Chain(firstVersion: Int, bucket: Int, seenIn: Int) derives GpuStruct, CanEqual

final case class Drawn(objectNumber: Int, eighths: Int) derives GpuStruct, CanEqual

final case class Samplers(baseColor: Int, normal: Int, surface: Int, emission: Int) derives GpuStruct, CanEqual

final case class SeenSphere(view: CullView, center: Pga3dVector, radius: Float) derives GpuStruct

final case class Vertex(position: VertexPosition, color: VertexColor, surface: VertexSurface) derives GpuStruct

final case class ReadVertex(position: Pga3dVector, u: Float, normal: Pga3dVector, v: Float, tangent: Pga3dPlane, color: Pga3dPlane) derives GpuStruct

/** Each field comes back changed by a factor or a number of its own, so two that are swapped or shifted are seen. All numbers are exact in
 * a `float`. */
class RecordsSuite extends GlslDeviceSuite {
  private val random = new Random(1)
  private val count = 1000

  private def int(): Int = random.between(-(1 << 30), 1 << 30)

  private def float(): Float = random.between(-(1 << 16), 1 << 16) / 64f

  private def vector(): Pga3dVector = Pga3dVector(float(), float(), float())

  private def color(): LinearColor = LinearColor(float(), float(), float())

  private def cell(): IVec3 = IVec3(int(), int(), int())

  test("a record takes the bytes of DESIGN.md") {
    assert(GpuStruct.sizeOf[ObjectBounds] == 32)
    assert(GpuStruct.sizeOf[ObjectPlace] == 48)
    assert(GpuStruct.sizeOf[ObjectExtra] == 16)
    assert(GpuStruct.sizeOf[ObjectLod] == 48)
    assert(GpuStruct.sizeOf[LodVersion] == 16)
    assert(GpuStruct.sizeOf[MaterialRow] == 96)
    assert(GpuStruct.sizeOf[DrawnObject] == 4)
    assert(GpuStruct.sizeOf[CullView] == 112)
    assert(GpuStruct.sizeOf[VertexPosition] == PositionStream.stride)
    assert(GpuStruct.sizeOf[VertexSurface] == SurfaceStream.stride)
    assert(GpuStruct.sizeOf[VertexColor] == ColorStream.stride)
  }

  test("coverage reads the first 48 bytes of a material") {
    val fields = GpuStruct[MaterialRow].kind match {
      case struct: GpuKind.Struct => struct.members.filter(_.offset < 48).map(_.name)
      case other => fail(s"$other")
    }
    assert(fields == ArraySeq("uvX", "opacity", "uvY", "threshold", "baseColorMap", "samplers", "own", "flags"))
  }

  deviceTest("ObjectBounds goes through a shader") {
    val records = ArraySeq.fill(count)(ObjectBounds(cell(), float(), vector(), int()))
    val found = shaded[ObjectBounds, ObjectBounds](records,
      "ObjectBounds(from.metres + ivec3(1, 2, 3), from.radius * 2.0, from.inside * vec3(4.0, 8.0, 16.0), from.chain + 4)")
    assert(found == records.map(r => ObjectBounds(moved(r.metres), r.radius * 2, scaled(r.inside), r.chain + 4)))
  }

  deviceTest("ObjectPlace goes through a shader") {
    val records = ArraySeq.fill(count)(ObjectPlace(cell(), int(), vector(), float(), Pga3dRotor(float(), float(), float(), float())))
    val found = shaded[ObjectPlace, ObjectPlace](records,
      """ObjectPlace(from.metres + ivec3(1, 2, 3), from.material + 4, from.inside * vec3(4.0, 8.0, 16.0), from.scale * 2.0,
        |  from.rotor * vec4(2.0, 4.0, 8.0, 16.0))""".stripMargin)
    assert(found == records.map { r =>
      ObjectPlace(moved(r.metres), r.material + 4, scaled(r.inside), r.scale * 2, Pga3dRotor(r.rotor.s * 2, r.rotor.xy * 4, r.rotor.xz * 8, r.rotor.yz * 16))
    })
  }

  deviceTest("ObjectExtra goes through a shader") {
    val records = ArraySeq.fill(count)(ObjectExtra(float(), int(), int(), int()))
    val found = shaded[ObjectExtra, ObjectExtra](records, "ObjectExtra(from.emission * 2.0, from.group + 1, from.lens + 3, from.colors + 2)")
    assert(found == records.map(r => ObjectExtra(r.emission * 2, r.group + 1, r.lens + 3, r.colors + 2)))
  }

  deviceTest("ObjectLod goes through a shader, an infinite end too") {
    val records = ArraySeq.tabulate(count)(i => ObjectLod(float(), float(), float(), float(), float(), float(), float(), float(), float(), float(), ball = i, number = -i)) :+
      ObjectLod(NodeLod(detail = 2, distances = ArraySeq(3, 5)), LodRange.all, ball = -1, number = 0)
    val found = shaded[ObjectLod, ObjectLod](records, "ObjectLod(from.begin, from.comes, from.end * 4.0, from.goes, from.detail * 2.0, from.band * 8.0, from.third, from.second, from.fifth, from.fourth, from.number, from.ball)")
    assert(found == records.map(r => ObjectLod(r.begin, r.comes, r.end * 4, r.goes, r.detail * 2, r.band * 8, r.third, r.second, r.fifth, r.fourth, r.number, r.ball)))
  }

  deviceTest("LodVersion goes through a shader, the infinite error of the end of a chain too") {
    val records = ArraySeq.fill(count)(LodVersion(float(), int(), int(), int())) :+ LodVersion.end
    val found = shaded[LodVersion, LodVersion](records,
      "LodVersion(from.error * 2.0, from.firstIndex + 1, from.indexCount + 2, from.vertexOffset + 3)")
    assert(found == records.map(r => LodVersion(r.error * 2, r.firstIndex + 1, r.indexCount + 2, r.vertexOffset + 3)))
    assert(found.last.error == Float.PositiveInfinity)
  }

  deviceTest("MaterialRow goes through a shader") {
    val records = ArraySeq.fill(count)(MaterialRow(
      uvX = vector(), opacity = float(), uvY = vector(), threshold = float(),
      baseColorMap = GpuHandle(int()), samplers = int(), own = int(), flags = int(),
      baseColor = color(), metallic = float(), emission = color(), roughness = float(),
      normalMap = GpuHandle(int()), surfaceMap = GpuHandle(int()), emissionMap = GpuHandle(int()), through = int()))
    val found = shaded[MaterialRow, MaterialRow](records,
      """MaterialRow(from.uvX * vec3(4.0, 8.0, 16.0), from.opacity * 2.0, from.uvY * 2.0, from.threshold * 4.0,
        |  from.baseColorMap + 1, from.samplers + 2, from.own + 3, from.flags + 4,
        |  from.baseColor * 4.0, from.metallic * 8.0, from.emission * 8.0, from.roughness * 16.0,
        |  from.normalMap + 5, from.surfaceMap + 6, from.emissionMap + 7, from.through + 8)""".stripMargin)
    assert(found == records.map(r => MaterialRow(
      uvX = scaled(r.uvX), opacity = r.opacity * 2, uvY = r.uvY * 2, threshold = r.threshold * 4,
      baseColorMap = GpuHandle(r.baseColorMap.index + 1), samplers = r.samplers + 2, own = r.own + 3, flags = r.flags + 4,
      baseColor = brighter(r.baseColor, 4), metallic = r.metallic * 8, emission = brighter(r.emission, 8), roughness = r.roughness * 16,
      normalMap = GpuHandle(r.normalMap.index + 5), surfaceMap = GpuHandle(r.surfaceMap.index + 6), emissionMap = GpuHandle(r.emissionMap.index + 7),
      through = r.through + 8)))
  }

  deviceTest("CullView goes through a shader") {
    val records = ArraySeq.fill(count) {
      CullView(FixedArray[Pga3dPlane, 6](Array.fill(6)(Pga3dPlane(float(), float(), float(), float()))), int(), int())
    }
    val found = shaded[CullView, CullView](records,
      """CullView(vec4[](from.planes[0] * 2.0, from.planes[1] * 4.0, from.planes[2] * 8.0, from.planes[3] * 16.0, from.planes[4] * 32.0,
        |  from.planes[5] * 64.0), from.list + 1, from.kind + 2, uint[](0u, 0u))""".stripMargin)
    for ((view, seen) <- records.zip(found)) {
      assert(seen.planes.elements.toSeq == view.planes.elements.toSeq.zipWithIndex.map((plane, i) => plane * (2 << i).toDouble))
      assert((seen.list, seen.kind) == (view.list + 1, view.kind + 2))
    }
  }

  deviceTest("the parts of a packed Int are read by a shader as they were packed, the largest ones too") {
    def upTo(bits: PackedBits): Int = if (random.nextInt(4) == 0) bits.largest else random.nextInt(bits.largest + 1)

    val chains = ArraySeq.fill(count)(Chain(upTo(ObjectBounds.firstVersion), upTo(ObjectBounds.bucket), upTo(ObjectBounds.seenIn)))
    val bounds = chains.map(chain => ObjectBounds(cell(), 1, vector(), ObjectBounds.chain(chain.firstVersion, chain.bucket, chain.seenIn)))
    assert(shaded[ObjectBounds, Chain](bounds, "Chain(firstVersionOf(from), bucketOf(from), viewKindsOf(from))", ObjectBounds.glsl) == chains)

    val drawn = ArraySeq.fill(count)(Drawn(upTo(DrawnObject.objectNumber), upTo(DrawnObject.eighths)))
    val packed = drawn.map(d => DrawnObject(d.objectNumber, d.eighths))
    assert(shaded[DrawnObject, Drawn](packed, "Drawn(objectOf(from), eighthsOf(from))", DrawnObject.glsl) == drawn)
    assert(shaded[Drawn, DrawnObject](drawn, "drawnObject(from.objectNumber, from.eighths)", DrawnObject.glsl) == packed)

    val samplers = ArraySeq.fill(count)(Samplers(random.nextInt(256), random.nextInt(256), random.nextInt(256), random.nextInt(256)))
    val rows = samplers.map(s => rowOf(MaterialRow.samplers(GpuHandle(s.baseColor), GpuHandle(s.normal), GpuHandle(s.surface), GpuHandle(s.emission))))
    assert(shaded[MaterialRow, Samplers](rows,
      "Samplers(baseColorSamplerOf(from), normalSamplerOf(from), surfaceSamplerOf(from), emissionSamplerOf(from))", MaterialRow.glsl) == samplers)
  }

  test("a number too large for its bits is refused by name") {
    for (wrong <- ArraySeq(1 << 19, -1)) {
      val message = intercept[IllegalArgumentException](ObjectBounds.chain(firstVersion = wrong, bucket = 0, seenIn = 0)).getMessage
      assert(message == s"the first version of an object is $wrong, a record has room for 0 to 524287")
    }
  }

  test("the planes of a view of a camera are those of its volume bit for bit") {
    for (_ <- 0 until 1000) {
      val camera = TestCameras.camera(random, limit = 1000)
      val origin = Pga3dPoint(Math.rint(camera.eye.x), Math.rint(camera.eye.y), Math.rint(camera.eye.z))
      val (found, expected) = (CullView(camera, origin, list = 3, ViewKind.Mirror), CullView(camera.volume(origin), list = 3, ViewKind.Mirror))
      assert(found.planes.elements.sameElements(expected.planes.elements) && found.kind == expected.kind && found.list == expected.list)
    }
  }

  deviceTest("a view may show a sphere where the volume of its camera may; one without planes shows all") {
    val mayShow = "int(mayShow(from.view, from.center, from.radius))"
    val spheres = ArraySeq.fill(20_000) {
      val camera = TestCameras.camera(random, limit = 1000)
      val radius = random.between(0.0, 30.0)
      (camera.volume(camera.eye), TestCameras.vector(random, 100), radius)
    }
    val inputs = spheres.map((volume, center, radius) => SeenSphere(CullView(volume, list = 0, ViewKind.Display), center, radius.toFloat))
    val found = shaded[SeenSphere, Int](inputs, mayShow, CullView.glsl)
    val expected = spheres.map((volume, center, radius) => if (volume.mayIntersectSphere(center.x, center.y, center.z, radius)) 1 else 0)
    assert(found == expected)
    assert(expected.sum > 1000 && expected.sum < 19_000)

    val everywhere = CullView(Pga3dConvexVolume(ArraySeq.empty), list = 0, ViewKind.Shadow)
    val seen = shaded[SeenSphere, Int](inputs.map(_.copy(view = everywhere, radius = 0)), mayShow, CullView.glsl)
    assert(seen.forall(_ == 1))
  }

  deviceTest("the streams of a mesh are read as they lie") {
    given Arena = Arena.ofAuto()
    val positions = PositionStream.allocate(count)
    val surface = SurfaceStream.allocate(count)
    val colors = ColorStream.allocate(count)
    for (i <- 0 until count) {
      positions(i) = vector().toPointUnsafe
      surface.setNormal(i, TestCameras.vector(random, 1))
      surface.setTangent(i, TestCameras.vector(random, 1), bitangentSign = if (i % 2 == 0) 1 else -1)
      surface.setUv(i, float(), float())
      colors.set(i, LinearColor(random.nextDouble(), random.nextDouble(), random.nextDouble()), alpha = random.nextDouble())
    }

    val vertices = ArraySeq.tabulate(count) { i =>
      Vertex(GpuArray[VertexPosition](positions.memory)(i), GpuArray[VertexColor](colors.memory)(i), GpuArray[VertexSurface](surface.memory)(i))
    }
    val found = shaded[Vertex, ReadVertex](vertices,
      """ReadVertex(positionOf(from.position), uvOf(from.surface).x, normalOf(from.surface), uvOf(from.surface).y, tangentOf(from.surface),
        |  colorOf(from.color))""".stripMargin, VertexPosition.glsl, VertexSurface.glsl, VertexColor.glsl)
    for (i <- 0 until count) {
      val vertex = found(i)
      assert(vertex.position == positions(i).toVectorUnsafe)
      assert((vertex.u.toDouble, vertex.v.toDouble) == (surface.u(i), surface.v(i)))
      assert((vertex.normal - surface.normal(i)).norm < 1e-6)
      assert((Pga3dVector(vertex.tangent.x, vertex.tangent.y, vertex.tangent.z) - surface.tangent(i)).norm < 1e-6)
      assert(vertex.tangent.w == surface.bitangentSign(i))
      assert(Math.abs(vertex.color.x - colors.color(i).r) < 1e-6 && Math.abs(vertex.color.y - colors.color(i).g) < 1e-6)
      assert(Math.abs(vertex.color.z - colors.color(i).b) < 1e-6 && Math.abs(vertex.color.w - colors.alpha(i)) < 1e-6)
    }
  }

  private def moved(cell: IVec3): IVec3 = IVec3(cell.x + 1, cell.y + 2, cell.z + 3)

  private def scaled(vector: Pga3dVector): Pga3dVector = Pga3dVector(vector.x * 4, vector.y * 8, vector.z * 16)

  private def brighter(color: LinearColor, times: Double): LinearColor = LinearColor(color.r * times, color.g * times, color.b * times)

  private def rowOf(samplers: Int): MaterialRow = MaterialRow(
    uvX = Pga3dVector(1, 0, 0), opacity = 1, uvY = Pga3dVector(0, 1, 0), threshold = 0,
    baseColorMap = GpuHandle(0), samplers = samplers, own = 0, flags = 0,
    baseColor = LinearColor.white, metallic = 0, emission = LinearColor.black, roughness = 1,
    normalMap = GpuHandle(0), surfaceMap = GpuHandle(0), emissionMap = GpuHandle(0), through = 0)
}
