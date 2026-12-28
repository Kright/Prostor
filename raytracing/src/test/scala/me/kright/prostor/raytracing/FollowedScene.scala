package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.pga3d.geom.{Pga3dEdge, Pga3dTriangle}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{HdrPicture, Radiance, Viewpoint}
import me.kright.prostor.model.Mesh
import me.kright.prostor.scene.*
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.scene.cull.ChosenVersion
import me.kright.prostor.vulkan.struct.{GpuArray, GpuUntypedAddress}

import java.lang.foreign.ValueLayout

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** A scene with its rays, and rays of a test through it. */
final class FollowedScene(scope: CloseableScope, glsl: ShadercCompiler, program: VulkanProgram, lods: LodRule[?], sizes: SceneSizes,
                          hasMeshlets: Boolean = false)(using device: VulkanDevice) {
  val scene: Scene = scope(new Scene(glsl, FollowedScene.dark, HdrPicture.formats(), lods, ArraySeq.empty, sizes, hasMeshlets = hasMeshlets, leastMeshlets = TestMeshlets.least))
  val rays: SceneRays = scope(new SceneRays(glsl, scene))
  private val triangles = mutable.HashMap[(Mesh, Int), ArraySeq[Pga3dTriangle]]()

  def frame(viewpoint: Viewpoint): Unit = device.queue.run("test/frame")(list => rays.follow(list, scene.select(list, viewpoint))).await()

  /** until all structures are built and copied */
  def settle(viewpoint: Viewpoint): Unit = {
    var quiet = 0
    while (quiet < 6) {
      frame(viewpoint)
      quiet = if (rays.pending == 0) quiet + 1 else 0
    }
  }

  /** what they meet from the viewpoint, in a frame of its own; the versions of all objects as displays show them with one sample */
  def met(viewpoint: Viewpoint, along: Seq[Pga3dVector]): (met: Seq[MetThing], shown: Seq[Int]) = {
    var ofFrame: FollowedReadback | Null = null
    device.queue.run("test/met") { list =>
      val seen = scene.select(list, viewpoint)
      ofFrame = trace(list, seen, rays.follow(list, seen), along)
    }
    ofFrame.nn.await()
  }

  /** In a frame of its own what is drawn of each object, with whole samples of eight, and what stands of it in the top structure; `stands` is null while there is none. */
  def standing(viewpoint: Viewpoint): (drawn: Seq[ChosenVersion], stands: Map[Int, Seq[(version: Int, mask: Int)]] | Null) = {
    var (isThere, count) = (false, 0)
    var ofChosen: VulkanReadback | Null = null
    var ofInstances: VulkanReadback | Null = null
    device.queue.run("test/standing") { list =>
      val seen = scene.select(list, viewpoint)
      count = seen.objectCount
      isThere = rays.follow(list, seen).bits != 0
      ofChosen = scope(new VulkanReadback("test/chosen", count * 4L))
      list.read(seen.chosen.buffer.slice(0, count), ofChosen.nn)
      val instances = rays.structures.nn.instances.buffer
      ofInstances = scope(new VulkanReadback("test/instances", instances.all.bytes))
      list.read(instances.all, ofInstances.nn)
    }
    val (chosen, instances) = (GpuArray[ChosenVersion](ofChosen.nn.await()), ofInstances.nn.await())
    val words = instances.toArray(ValueLayout.JAVA_INT).nn.grouped(16).takeWhile(words => words(14) != 0 || words(15) != 0).toSeq
    (drawn = Seq.tabulate(count)(chosen(_)),
      stands = if (!isThere) null else words.groupMap(_(12) & 0xffffff)(words => (version = RayThing.version.of(words(13)), mask = words(12) >>> 24)))
  }

  def trace(list: VulkanCommandList, seen: SceneSelection, through: GpuUntypedAddress, along: Seq[Pga3dVector]): FollowedReadback = {
    val asked = scope(new VulkanBuffer[TestRay]("test/asked", along.size))
    val met = scope(new VulkanBuffer[MetThing]("test/met", along.size))
    val eye = seen.viewpoint.position - seen.viewpoint.origin
    device.uploads.write(asked.all)(i => TestRay(eye, FollowedScene.rayMetres.toFloat, along(i)))
    list.writes(met).compute("test/trace") { compute =>
      compute.bind(program)
      compute.push(MetPush(asked.address, met.output, through, along.size))
      compute.dispatch(VulkanGlslSuite.groups(along.size), 1, 1)
    }
    val (ofMet, ofChosen) = (scope(new VulkanReadback("test/met", met.all.bytes)), scope(new VulkanReadback("test/chosen", seen.objectCount * 4L)))
    list.read(met.all, ofMet)
    list.read(seen.chosen.buffer.slice(0, seen.objectCount), ofChosen)
    new FollowedReadback(ofMet, ofChosen, along.size, seen.objectCount)
  }

  /** the slots of what stands in the scene */
  def slots(objectCount: Int): Seq[Int] = (0 until objectCount).filter(slot => scene.tables.objects.partAt(slot) != null)

  /** The nearest of `slots` in the versions of `shown`, in doubles.
   *
   * @return its distance, infinite for none; `unsure` where the ray goes along a triangle or near an edge */
  def nearest(slots: Seq[Int], shown: Seq[Int], from: Pga3dPoint, along: Pga3dVector): (metres: Double, slot: Int, unsure: Boolean) = {
    val ray = Pga3dEdge(from, from + along * FollowedScene.rayMetres)
    var (metres, found) = (Double.PositiveInfinity, -1)
    var unsureFrom = Double.PositiveInfinity
    for (slot <- slots) {
      val sphere = scene.tables.objects.sphere(slot)
      if (ray.distanceTo(sphere.center) < sphere.r + 0.1) {
        val part = scene.tables.objects.partAt(slot).nn
        val place = TestParts.standing(part.node, slot - slots.find(scene.tables.objects.partAt(_) eq part).get)
        for (inMesh <- trianglesOf(part.mesh, shown(slot))) {
          val triangle = inMesh.map(place(_))
          val plane = triangle.normalizedPlane
          val (before, after) = (plane v ray.a, plane v ray.b)
          if (triangle.area > 1e-9 && before * after < 0) {
            val share = before / (before - after)
            val (ofB, ofC) = triangle.getInterpolationFactors(ray.interpolatedPoint(share))
            val margin = Math.min(Math.min(ofB, ofC), 1 - ofB - ofC)
            val away = share * FollowedScene.rayMetres
            val isAlong = Math.abs(before - after) < 1e-2 * FollowedScene.rayMetres
            if (Math.abs(margin) < (if (isAlong) 0.1 else 1e-3)) unsureFrom = Math.min(unsureFrom, away)
            if (margin >= 0 && away < metres) {
              metres = away
              found = slot
            }
          }
        }
      }
    }
    (metres, found, unsureFrom < metres + 0.01)
  }

  private def trianglesOf(mesh: PooledMesh, version: Int): ArraySeq[Pga3dTriangle] = {
    val lod = mesh.lodOf(version)
    triangles.getOrElseUpdate((mesh.mesh, lod), {
      val ofLod = mesh.mesh.triangles(lod)
      ArraySeq.tabulate(ofLod.size)(ofLod(_))
    })
  }
}


object FollowedScene {
  private val rayMetres = 1000.0
  private val dark = new Moonless(Radiance(0, 0, 0))
}
