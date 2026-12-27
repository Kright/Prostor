package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dTriangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.leaves.{CutOutMasks, LeafCloud, LeafMaterial, LeafThinner, LeafVisibility, ShownTriangles}
import me.kright.prostor.model.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

class FoliageBuilderSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val cutOut = LeafMaterial(isTwoSided = true, _ => 0.5)
  private val whole = LeafMaterial(isTwoSided = true, _ => 1)

  private def built(mesh: Mesh, leaves: LeafMaterial): Mesh = LodBuilder.build(mesh, leaves = leaves)

  private lazy val crown = built(MeshShapes.crown(count = 260, side = 1.5), cutOut)
  private lazy val fineCrown = built(MeshShapes.crown(count = 6000, side = 0.3), cutOut)
  private lazy val sparse = built(MeshShapes.leaves(5000), whole)
  private lazy val lawn = built(MeshShapes.lawn(blades = 4000), whole)

  private def round(u: Double, v: Double): Boolean = Math.hypot(u - 0.5, v - 0.5) < 0.4

  private def full(u: Double, v: Double): Boolean = true

  test("each version has about half of the leaves, down to those of a few pixels, and errors grow") {
    for ((mesh, most) <- Vector((crown, 128), (fineCrown, 128), (sparse, 1024), (lawn, 128))) {
      assert(mesh.lods.last.indexCount <= 3 * most, s"${mesh.lods}")
      for ((finer, coarser) <- mesh.lods.zip(mesh.lods.tail)) {
        assert(coarser.indexCount <= 0.7 * finer.indexCount)
        assert(coarser.error > finer.error)
      }
      assert(mesh.lods.last.error <= 0.2 * mesh.sphere.r)
    }
  }

  for ((name, mesh, isThere) <- Vector[(String, () => Mesh, (Double, Double) => Boolean)](
    ("a crown of cut-out squares", () => crown, round), ("a crown of small ones", () => fineCrown, round),
    ("leaves far from each other", () => sparse, full), ("a lawn", () => lawn, full))) {
    test(s"$name: where a pixel is as large as the error, each version covers as much, is as bright, and few pixels tell it from the first") {
      for (lod <- 1 until mesh().lods.size) {
        val shots = LeafShot.pairs(mesh(), lod, LeafShot.views, isTwoSided = true, isThere)
        val coverage = shots.map(_._2.coverage).sum / shots.map(_._1.coverage).sum
        val light = shots.map(shot => shot._2.meanLight * shot._2.coverage).sum / shots.map(shot => shot._1.meanLight * shot._1.coverage).sum / coverage
        val missed = shots.map((first, version) => version.missed(first)).sum / shots.size
        val clue = f"version $lod, error ${mesh().lods(lod).error}%.3f: coverage $coverage%.3f, light $light%.3f, missed $missed%.3f"
        assert(Math.abs(coverage - 1) < 0.06, clue)
        assert(Math.abs(light - 1) < 0.06, clue)
        assert(missed < 0.04, clue)
      }
    }
  }

  test("sparse twigs on their squares and dense ones cover as much in every version") {
    for (radius <- Vector(0.2, 0.55)) {
      val source = MeshShapes.crown(count = 1500, side = 0.6)
      val image = RawImage("disc", 64, 64)((x, y) => if (Math.hypot(x - 31.5, y - 31.5) < 64 * radius) 0xff406020 else 0)
      val material = Material("twigs", MaterialState.CutOut(0.5), doubleSided = true, baseColorMap = Texture(image, Wrap.Clamp, Wrap.Clamp, smooth = true))
      val mesh = ModelAssertions.parts(ModelImport.prepare(Model(source, material), _ => ()))(0).mesh
      assert(mesh.lods.size >= 5)
      for (lod <- 1 until mesh.lods.size) {
        val shots = LeafShot.pairs(mesh, lod, LeafShot.views, isTwoSided = true, (u, v) => Math.hypot(u - 0.5, v - 0.5) < radius)
        val coverage = shots.map(_._2.coverage).sum / shots.map(_._1.coverage).sum
        assert(Math.abs(coverage - 1) < 0.06, s"radius $radius, version $lod: coverage $coverage")
      }
    }
  }

  test("the leaves of a version are among those of the finer one") {
    val source = MeshShapes.crown(count = 2000, side = 0.4)
    val triangles = source.triangles(lod = 0)
    val normals = FlatArray.from(Iterator.tabulate(triangles.size)(t => source.surface.normal(source.indices(3 * t))))
    val versions = LeafThinner(LeafCloud(triangles, normals, opacity = 0.5, isTwoSided = true)).versions(farthest = 1, fewest = 32)
    assert(versions.size >= 5)
    for ((finer, coarser) <- versions.zip(versions.tail)) {
      assert(coarser.sources.toSet.subsetOf(finer.sources.toSet))
      assert(coarser.sources.distinct.length == coarser.size)
    }
  }

  test("light differs by the normals that turn to the eye, not by which side of a leaf is its front") {
    val source = MeshShapes.crown(count = 500, side = 0.6)
    val triangles = source.triangles(lod = 0)
    val normals = FlatArray.from(Iterator.tabulate(triangles.size)(t => source.surface.normal(source.indices(3 * t))))

    def seen(turned: Boolean, away: Boolean, isTwoSided: Boolean): LeafVisibility = {
      val shown = if (turned) FlatArray.from(triangles.toArray.map(t => Pga3dTriangle(t.c, t.b, t.a))) else triangles
      LeafVisibility(LeafCloud(shown, if (away) FlatArray.from(normals.toArray.map(-_)) else normals, opacity = 0.5, isTwoSided))
    }

    val first = seen(turned = false, away = false, isTwoSided = true)
    assert(first.lightDifferenceTo(first) == 0.0)
    assert(seen(turned = true, away = true, isTwoSided = true).lightDifferenceTo(first) < 1e-9)
    assert(seen(turned = false, away = true, isTwoSided = true).lightDifferenceTo(first) > 0.1)
    val upwards = Vector(1.0, -1.0).map { y =>
      LeafVisibility(LeafCloud(triangles, FlatArray.from(Iterator.fill(triangles.size)(Pga3dVector(0, y, 0))), opacity = 0.5, isTwoSided = false))
    }
    assert(Math.abs(upwards(0).lightDifferenceTo(upwards(1)) - 4 / Math.sqrt(3)) < 1e-9)
  }

  test("a crown of so few leaves that chance makes it brighter or darker is no version") {
    for (count <- Vector(260, 300, 400, 1500)) {
      val source = MeshShapes.crown(count, side = 1.5)
      val triangles = source.triangles(lod = 0)
      val normals = FlatArray.from(Iterator.tabulate(triangles.size)(t => source.surface.normal(source.indices(3 * t))))
      val cloud = LeafCloud(triangles, normals, opacity = 0.5, isTwoSided = true)
      val versions = LeafThinner(cloud).versions(farthest = 3, fewest = 1)
      assert(versions.nonEmpty)
      for (version <- versions) {
        val shown = FlatArray.from(Iterator.tabulate(version.size)(i => if (version.isTurned(i)) -normals(version.sources(i)) else normals(version.sources(i))))
        val leaves = LeafCloud(version.triangles, shown, opacity = 0.5, isTwoSided = true)
        assert(LeafVisibility(leaves).lightDifferenceTo(LeafVisibility(cloud)) <= 0.09, s"$count leaves, a version of ${version.size}")
      }
    }
  }

  test("a leaf that stands for itself alone stays as it was, with its vertices") {
    val source = MeshShapes.crown(count = 260, side = 1.5)
    val prepared = LodBuilder.build(source, leaves = cutOut)
    for (vertex <- 0 until source.positions.size) assert(prepared.positions(vertex) == source.positions(vertex))
    val large = MeshShapes.joined(MeshShapes.crown(count = 20, side = 2.0), MeshShapes.crown(count = 3000, side = 0.05))
    val mixed = LodBuilder.build(large, leaves = whole)
    val ofLarge = Set.from(large.triangles(lod = 0).toArray.take(40))
    val kept = mixed.triangles(lod = 1).toArray.count(ofLarge.contains)
    assert(kept >= 35)
  }

  test("leaves seen from the front alone are never turned over and show as much from each side as before") {
    val source = MeshShapes.crown(count = 3000, side = 0.4)
    val mesh = LodBuilder.build(source, leaves = LeafMaterial(isTwoSided = false, _ => 1))
    val facings = source.triangles(lod = 0).toArray.map(facing)
    assert(mesh.lods.size >= 5)
    for (lod <- 1 until mesh.lods.size) {
      assert(mesh.triangles(lod).toArray.forall(triangle => facings.exists(source => (source - facing(triangle)).norm < 1e-3)))
      for ((first, version) <- LeafShot.pairs(mesh, lod, LeafShot.views ++ LeafShot.views.map(-_), isTwoSided = false, full)) {
        assert(Math.abs(version.coverage / first.coverage - 1) < 0.25, s"version $lod")
      }
    }
  }

  private def facing(triangle: Pga3dTriangle): Pga3dVector =
    Pga3dVector.crossRightHanded(triangle.ab, triangle.ac).normalizedByNorm

  test("narrow blades grow wide, not long: a version stands as high as the lawn did") {
    for (lod <- lawn.lods.indices) {
      val top = lawn.triangles(lod).toArray.flatMap(_.vertices).map(_.y).max
      assert(top < 0.35 + 0.5 * lawn.lods(lod).error, s"version $lod")
    }
  }

  test("a trunk in one mesh with its leaves gets the versions of a body, the leaves theirs") {
    val trunk = MeshShapes.beveledPost(width = 0.4, length = 5, bevel = 0.1, cells = 40)
    val leaves = MeshShapes.crown(count = 2000, side = 0.4)
    val tree = built(MeshShapes.joined(trunk, leaves), cutOut)
    val ofTrunk = LodBuilder.build(trunk).lods

    // the squares have uv, the trunk has none
    def leavesIn(lod: Int): Int = {
      val shown = ShownTriangles(tree, WideIndices.of(tree, lod))
      (0 until shown.triangles.size).count(t => Vector.tabulate(3)(i => tree.surface.u(shown.indices(3 * t + i))).distinct.size > 1)
    }

    for ((version, lod) <- tree.lods.zipWithIndex) {
      val inTrunk = version.indexCount / 3 - leavesIn(lod)
      assert(ofTrunk.map(_.indexCount / 3).contains(inTrunk))
      if (version.error > 2 * ofTrunk(1).error) assert(inTrunk < ofTrunk(0).indexCount / 3, s"version $lod")
    }
    assert(leavesIn(tree.lods.size - 1) <= 128)
    assert(tree.lods.map(_.error) == tree.lods.map(_.error).sorted)
  }

  test("what is no foliage gets the versions it had, whatever its material says") {
    val terrain = MeshShapes.terrain(cells = 60, minX = 0, minZ = 0, side = 3, MeshShapes.noisy)
    val random = Random(4)
    def turned(): Pga3dVector = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm
    val shapes = Vector(
      "a hill" -> terrain,
      "a sphere of loose triangles that touch" -> MeshShapes.flatShaded(MeshShapes.sphere(rings = 30)),
      "slats" -> squares(200)(_ => Pga3dVector.y),
      "windows of a house" -> squares(200)(i => Vector(Pga3dVector.x, Pga3dVector.y, Pga3dVector.z)(i % 3)),
      "a few leaves" -> MeshShapes.crown(count = 20, side = 0.5),
      "twigs, loose tubes all ways" -> tubes(100)(_ => turned()),
      "a wall with a few leaves" -> MeshShapes.joined(MeshShapes.terrain(cells = 60, minX = 0, minZ = 0, side = 9, MeshShapes.noisy), MeshShapes.leaves(200)),
      "sheets as large as all of them" -> squares(100, side = 20)(_ => turned()),
      "a meadow of tufts" -> MeshShapes.tufts(count = 1500, side = 1.1, over = 190),
      "a hedge" -> MeshShapes.tufts(count = 500, side = 1.3, over = 130, across = 3))
    for ((name, mesh) <- shapes) {
      val (asBody, asLeaves) = (LodBuilder.build(mesh), LodBuilder.build(mesh, leaves = whole))
      assert(asLeaves.lods == asBody.lods, name)
      assert(MeshAssertions.bytes(asLeaves.indices.memory) == MeshAssertions.bytes(asBody.indices.memory), name)
      assert(MeshAssertions.bytes(asLeaves.positions.memory) == MeshAssertions.bytes(asBody.positions.memory), name)
    }
    assert(LodBuilder.build(squares(200)(_ => turned()), leaves = whole).lods.size > 3)
  }

  test("a small lawn of few blades and a dense thicket are foliage still") {
    for (mesh <- Vector(MeshShapes.lawn(blades = 1000), MeshShapes.tufts(count = 1500, side = 1.1, over = 15))) {
      assert(LodBuilder.build(mesh, leaves = whole).lods.size >= LodBuilder.build(mesh).lods.size + 2)
    }
  }

  /** in a cube of 4 m */
  private def squares(count: Int, side: Double = 0.3)(facing: Int => Pga3dVector): Mesh = {
    val random = Random(6)
    val points = Array.tabulate(count) { i =>
      val along = Pga3dVector.crossRightHanded(facing(i), Pga3dVector(0.6, 0.64, 0.48)).normalizedByNorm * side
      val across = Pga3dVector.crossRightHanded(facing(i), along).normalizedByNorm * side
      val corner = Pga3dPoint(4 * random.nextDouble(), 4 * random.nextDouble(), 4 * random.nextDouble()) - (along + across) * 0.5
      Array(corner, corner + along, corner + along + across, corner + across)
    }.flatten
    Mesh("squares", FlatArray.from(points), Array.tabulate(count)(leaf => Array(0, 1, 2, 0, 2, 3).map(4 * leaf + _)).flatten)
  }

  /** of 8 sides, open at both ends */
  private def tubes(count: Int)(along: Int => Pga3dVector): Mesh = {
    val random = Random(7)
    val points = Array.tabulate(count) { i =>
      val axis = along(i)
      val right = Pga3dVector.crossRightHanded(axis, Pga3dVector(0.6, 0.64, 0.48)).normalizedByNorm * 0.02
      val up = Pga3dVector.crossRightHanded(axis, right)
      val foot = Pga3dPoint(4 * random.nextDouble(), 4 * random.nextDouble(), 4 * random.nextDouble())
      Array.tabulate(16)(k => foot + right * Math.cos(Math.PI * k / 4) + up * Math.sin(Math.PI * k / 4) + axis * (0.4 * (k / 8)))
    }.flatten
    val triangles = Array.tabulate(8)(k => Array(k, (k + 1) % 8, 8 + k, (k + 1) % 8, 8 + (k + 1) % 8, 8 + k)).flatten
    Mesh("tubes", FlatArray.from(points), Array.tabulate(count)(tube => triangles.map(16 * tube + _)).flatten)
  }

  test("leaves are cut out or seen from both sides under all materials, and turned over where all of them show both") {
    val masks = CutOutMasks()
    val cut = Material("cut", MaterialState.CutOut(0.3))
    val sheet = Material("sheet", doubleSided = true)
    val body = Material("body")
    for ((materials, isTwoSided) <- Vector(ArraySeq(cut) -> false, ArraySeq(sheet) -> true, ArraySeq(cut.copy(doubleSided = true), sheet) -> true, ArraySeq(cut, sheet) -> false)) {
      assert(LeafMaterial.of(materials, masks).nn.isTwoSided == isTwoSided)
    }
    for (materials <- Vector(ArraySeq.empty[Material], ArraySeq(body), ArraySeq(cut, body), ArraySeq(sheet, body))) {
      assert(LeafMaterial.of(materials, masks) == null)
    }
  }

  test("the opacity of leaves is the share of the alpha under their own uv, wrapped, turned and compared as the shader does") {
    // alpha grows along u from 0 to 1 in the upper half, nothing in the lower one
    val image = RawImage("ramp", 256, 64)((x, y) => if (y < 32) x << 24 else 0)
    def texture(wrap: Wrap): Texture = Texture(image, wrap, wrap, smooth = true)
    def leaf(u0: Double, v0: Double, u1: Double, v1: Double): ShownTriangles = {
      val corners = Array(Pga3dPoint(0, 0, 0), Pga3dPoint(1, 0, 0), Pga3dPoint(1, 1, 0), Pga3dPoint(0, 1, 0))
      val mesh = Mesh("leaf", FlatArray.from(corners), Array(0, 1, 2, 0, 2, 3), FlatArray.from(Array(Uv(u0, v0), Uv(u1, v0), Uv(u1, v1), Uv(u0, v1))))
      ShownTriangles(mesh, WideIndices.of(mesh, lod = 0))
    }
    val material = Material("leaf", MaterialState.CutOut(0.25), baseColorMap = texture(Wrap.Repeat))
    val upper = leaf(0, 0, 1, 0.5)
    for ((shown, of, expected) <- Vector(
      (upper, material, 0.75), (leaf(0, 0, 1, 1), material, 0.375), (leaf(5, -3, 6, -2.5), material, 0.75), (leaf(0.5, 0, 1, 0.5), material, 1.0),
      (leaf(1, 0, 3, 0.5), material.copy(baseColorMap = texture(Wrap.Clamp)), 1.0), (leaf(1, 0, 1.5, 0.5), material.copy(baseColorMap = texture(Wrap.Mirror)), 1.0),
      (upper, material.copy(opacity = 0.5), 0.5), (upper, material.copy(state = MaterialState.Blended), 0.5), (upper, material.copy(state = MaterialState.Opaque), 1.0),
      (upper, material.copy(uv = UvTransform(offset = Uv(0, 0.5))), 0.0), (upper, material.copy(baseColorMap = null), 1.0),
      (upper, material.copy(baseColorMap = Texture(EncodedImage("broken", Array[Byte](1, 2, 3)), Wrap.Repeat, Wrap.Repeat, smooth = true)), 0.5))) {
      assert(Math.abs(CutOutMasks().shareOf(of, shown) - expected) < 0.04, s"$of")
    }
  }

  test("a model: foliage by its materials, the same bytes on any number of threads and in two runs") {
    val meshes = Vector(400, 1000).map(MeshShapes.crown(_, side = 0.6))

    def modelOf(material: Material): Model =
      new Model(Node("wood", Placement.id, ArraySeq.from(meshes.map(MeshPart(_, material))), children = ArraySeq.empty), ArraySeq.empty)

    val leaves = modelOf(Material("leaves", MaterialState.CutOut(0.5), doubleSided = true, baseColorMap = TestModels.resource("rgba8.png")))
    val first = ModelImport.prepare(leaves, _ => ())
    assert(ModelAssertions.parts(first).forall(_.mesh.lods.size >= 4))
    TestExecutors.each((name, executor) => ModelAssertions.assertSameModel(ModelImport.prepare(leaves, executor), first, name))
    assert(ModelAssertions.parts(ModelImport.prepare(modelOf(Material("body")), _ => ())).forall(_.mesh.lods.size == 1))
  }

  test("leaves of no area, in one place, of any size: every number is one, no version is empty") {
    val leaves = MeshShapes.crown(count = 200, side = 0.5)

    def moved(name: String)(place: (Pga3dPoint, Int) => Pga3dPoint): (String, Mesh) =
      name -> Mesh(name, FlatArray.from(Iterator.tabulate(leaves.positions.size)(i => place(leaves.positions(i), i))), Array.tabulate(leaves.indices.size)(leaves.indices(_)))

    val meshes = Vector(
      moved("every third without area")((p, i) => if (i / 4 % 3 == 0) Pga3dPoint(1, 1, 1) else p),
      moved("all without area")((_, _) => Pga3dPoint(1, 1, 1)),
      moved("one place, turned all ways")((p, i) => (p - leaves.positions(i / 4 * 4)).toPointUnsafe),
      moved("in one plane")((p, _) => Pga3dPoint(p.x, 0, p.z)),
      moved("needles")((p, i) => if (i % 4 < 2) p else leaves.positions(i / 4 * 4 + 3 - i % 4) + Pga3dVector(1e-7, 0, 0)),
      moved("a micrometre")((p, _) => (p.toVectorUnsafe * 1e-6).toPointUnsafe),
      moved("1000 km")((p, _) => (p.toVectorUnsafe * 1e6).toPointUnsafe))
    for ((name, mesh) <- meshes; material <- Vector(cutOut, LeafMaterial(isTwoSided = false, _ => 1))) {
      val prepared = MeshPreparer.prepare(mesh, withTangents = true, leaves = material)
      MeshAssertions.assertSound(prepared)
      assert(prepared.lods.forall(_.indexCount > 0), name)
      for (i <- 0 until prepared.positions.size) assert(prepared.positions(i).toVectorUnsafe.norm.isFinite, name)
    }
  }
}
