package me.kright.prostor.scene.question

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.scene.{BucketCounts, DrawBucket, MaterialCoverage, MeshCounts, ViewCounts, ViewKind, ViewSide, given}
import me.kright.prostor.scene.cull.ChosenVersion
import me.kright.prostor.scene.gpu.{PlacedPart, PooledStreams}

import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*

/** Counts the objects of one view of a [[SceneQuestion]] that is answered. */
private[scene] final class ViewTally(question: SceneQuestion, view: AskedView, bucketAt: Int => DrawBucket) {
  private var drawn = 0
  private var switching = 0
  private var covered = 0
  private var coveredTriangles = 0L
  private var meshlets = 0
  private var meshletsLeftOut = 0
  private var trianglesLeftOut = 0L
  private var notForKind = 0
  private var ended = 0
  private var notBegun = 0
  private val beyond = new Array[Int](ViewSides.count)
  // by the number of a bucket
  private val objectsOf = new Array[Int](question.bucketCount + 1)
  private val trianglesOf = new Array[Long](question.bucketCount + 1)
  /** objects by version */
  private val ofMeshes = new java.util.IdentityHashMap[PooledStreams, Array[Int]]()
  /** triangles by version, of those objects */
  private val leftOutOf = new java.util.IdentityHashMap[PooledStreams, Array[Long]]()

  def add(placed: PlacedPart): Unit = {
    if (!placed.isFor(view.kind)) {
      notForKind += placed.count
      return
    }
    FastRange.cfor(placed.firstSlot, _ < placed.firstSlot + placed.count, _ + 1) { slot =>
      if (question.shownAt(slot).isNothing) {
        if (question.shownAt(slot).isBeginning) notBegun += 1 else ended += 1
      }
      else if (view.isSeen(slot)) {
        if (view.isDrawn(slot)) addDrawn(placed, slot, question.shownAt(slot)) else addCovered(placed, question.shownAt(slot))
      } else beyond(view.sides.sideOf(question.ballOf(placed, slot)).ordinal) += 1
    }
  }

  def counts: ViewCounts = {
    val buckets = (1 to question.bucketCount).filter(objectsOf(_) > 0).map { number =>
      val bucket = bucketAt(number)
      val draws = if (bucket.coverage == MaterialCoverage.Blended) objectsOf(number) else view.drawsOf(number)
      BucketCounts(bucket, objectsOf(number), draws, trianglesOf(number))
    }
    val meshes = for ((streams, objects) <- ofMeshes.asScala; version <- objects.indices if objects(version) > 0) yield {
      val leftOut = if (leftOutOf.containsKey(streams)) leftOutOf.get(streams)(version) else 0L
      MeshCounts(streams.mesh.name, version, objects.length, objects(version), objects(version).toLong * trianglesIn(streams, version) - leftOut)
    }
    ViewCounts(view.name, view.kind, isShown = view.kind == ViewKind.Mirror || view.screen != null, drawn, switching,
      ViewSide.values.to(ArraySeq).map(side => (side = side, objects = beyond(side.ordinal))),
      notForKind, ended, notBegun, covered, coveredTriangles, meshlets, meshletsLeftOut, trianglesLeftOut,
      buckets.sortBy(-_.triangles).to(ArraySeq),
      meshes.to(ArraySeq).sortBy(mesh => (-mesh.triangles, mesh.mesh, mesh.version)))
  }

  private def addDrawn(placed: PlacedPart, slot: Int, shown: ChosenVersion): Unit = {
    val streams = placed.streams
    val version = placed.part.mesh.lodOf(shown.version)
    drawn += 1
    objectsOf(placed.bucket) += 1
    addVersion(placed, version)
    if (shown.eighths > 0) switching += 1
    if (shown.isBetweenVersions) addVersion(placed, version + 1)
    val left = view.leftOutOf(slot)
    if (left != null) {
      meshlets += streams.meshlets(version).count - left.meshlets
      meshletsLeftOut += left.meshlets
      trianglesLeftOut += left.triangles
      trianglesOf(placed.bucket) -= left.triangles
      leftOutOf.computeIfAbsent(streams, _ => new Array[Long](streams.lodCount))(Math.max(version, streams.mesh.firstLod)) += left.triangles
    }
  }

  private def addCovered(placed: PlacedPart, shown: ChosenVersion): Unit = {
    val streams = placed.streams
    val version = placed.part.mesh.lodOf(shown.version)
    covered += 1
    coveredTriangles += trianglesIn(streams, version) + (if (shown.isBetweenVersions) trianglesIn(streams, version + 1) else 0)
  }

  private def addVersion(placed: PlacedPart, version: Int): Unit = {
    val streams = placed.streams
    ofMeshes.computeIfAbsent(streams, _ => new Array[Int](streams.lodCount))(Math.max(version, streams.mesh.firstLod)) += 1
    trianglesOf(placed.bucket) += trianglesIn(streams, version)
  }

  private def trianglesIn(streams: PooledStreams, version: Int): Int = streams.lod(version).indexCount / 3
}
