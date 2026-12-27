package me.kright.prostor.tracks

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.VulkanDevice

import scala.collection.immutable.ArraySeq
import scala.util.Random

class GroundTracksSuite extends SceneSuite {
  import TestTrack.*

  /** it shows its strength */
  private def bright(opacity: Double = 1): TrackKind =
    TrackKind(glowing("bright", MaterialState.Marking(0)).copy(opacity = opacity))

  private def withTracks[T](kind: TrackKind, metres: Double = 200, environment: Environment = dark)(body: (Scene, GroundTracks) => T)(using VulkanDevice): T = {
    withScene(environment, new OneVersion(0)) { scene =>
      val tracks = new GroundTracks(scene, kind, metres)
      try body(scene, tracks) finally tracks.close()
    }
  }

  private def watching(from: Pga3dPoint, to: Pga3dPoint, width: Int = 640, height: Int = 640, fovY: Double = 0.8): Viewpoint =
    Viewpoint(from, ArraySeq(ViewGroup(Camera(Placement.looking(from, to).pose, fovY, width.toDouble / height), x = 0, y = 0, width, height)))

  private def road(scene: Scene): SceneNode = {
    scene.add(scene.load(Model(MeshShapes.terrain(cells = 8, minX = -400, minZ = -400, side = 800, (_, _) => 0.0), Material("road", baseColor = LinearColor(0.12, 0.12, 0.12), roughness = 0.9))), Placement.id)
  }

  /** mean red of the middle of a picture */
  private def middle(pixels: HdrTestPixels, half: Int): Double = {
    val at = for (y <- pixels.height / 2 - half until pixels.height / 2 + half; x <- pixels.width / 2 - half until pixels.width / 2 + half) yield pixels.nits(x, y).r
    at.sum / at.size
  }

  deviceTest("a strip in a bend through several pieces has no hole and covers no place twice") {
    withTracks(bright(opacity = 0.5)) { (scene, tracks) =>
      slide(tracks, tracks.source(), metres = 45, step = 0.13, width = 0.6)(bend(radius = 7.5))
      assert(shown(tracks).size >= 3)
      val seen = drawn(scene, watching(Pga3dPoint(0, 22, -1), Pga3dPoint(0, 0, 0)), samples = 1).save("track-bend")
      val lit = seen.all.map(seen.nits(_, _).r).filter(_ > 0)
      assert(lit.size > 8000)
      assert(lit.forall(_ < 0.51 * glow), s"${lit.max}")
      assert(lit.count(_ < 0.49 * glow) < 0.03 * lit.size, "only the ends are weaker")
    }
  }

  deviceTest("pieces meet bit for bit, far from the origin too") {
    withTracks(bright()) { (_, tracks) =>
      slide(tracks, tracks.source(), metres = 70, step = 0.17)(way => bend(radius = 30)(way) + Pga3dVector(5321.3, 87.1, -7003.7))
      val pieces = shown(tracks).map(edges)
      assert(pieces.size >= 4)
      for ((before, after) <- pieces.zip(pieces.drop(1))) {
        val (last, first) = (before.last, after.head)
        assert(last.left == first.left && last.right == first.right && last.opacity == first.opacity)
        assert(Math.abs(last.along - first.along - Math.rint(last.along - first.along)) < 1e-5)
      }
    }
  }

  deviceTest("a strip comes from nothing over 40 cm and goes so, however it ends, right after a joint of pieces too") {
    for (isLifted <- Seq(false, true); metres <- 6.0 +: (120 to 190).map(_ / 10.0)) withTracks(bright()) { (_, tracks) =>
      val source = tracks.source()
      source.touch(straight(0), up, 0.2, 0)
      slide(tracks, source, metres, step = 0.1)(way => straight(way + 0.1))
      if (isLifted) source.lift() else source.touch(straight(metres + 0.2), up, 0.2, 0)
      tracks.advance(0)

      val strip = shown(tracks).flatMap(edges).distinct
      val end = strip.last.middle.z
      assert(strip.head.opacity == 0 && strip.last.opacity == 0)
      assert(strip.head.middle.z == 0 && Math.abs(end - metres - 0.1) < 0.001)
      for (edge <- strip) assert(edge.opacity <= Math.min(edge.middle.z, end - edge.middle.z) / 0.4 + 0.01, s"$metres: $edge")
      assert(strip.count(_.opacity > 0.99) >= 2 * metres - 3)
    }
  }

  deviceTest("short strokes share a piece, and between them is nothing") {
    withTracks(bright(), metres = 400) { (scene, tracks) =>
      slide(tracks, tracks.source(), metres = 20, step = 0.05, strength = way => if (way % 4 < 1.5) 1 else 0)(way => Pga3dPoint(way - 10, 0, 0))
      assert(shown(tracks).size <= 3)
      val seen = drawn(scene, watching(Pga3dPoint(0, 24, -0.1), Pga3dPoint(0, 0, 0)))
      val columns = (0 until seen.width).map(x => (0 until seen.height).map(seen.nits(x, _).r).max > 0.5 * glow)
      val starts = columns.zip(columns.drop(1)).count((before, now) => !before && now)
      assert(starts == 5)
    }
  }

  deviceTest("a track is within a centimetre of the way of its wheel, as strong as it was asked to, at 30 frames a second and at 300") {
    def strengthAt(way: Double): Double = 0.6 + 0.4 * Math.sin(way / 3)

    val (radius, metres) = (12.0, 40.0)
    for (step <- Seq(0.05, 0.5)) withTracks(bright()) { (_, tracks) =>
      slide(tracks, tracks.source(), metres, step, strength = strengthAt)(bend(radius))
      val strip = shown(tracks).flatMap(edges)
      for ((a, b) <- strip.zip(strip.drop(1)); share <- Seq(0.0, 0.5)) {
        val between = a.middle + (b.middle - a.middle) * share
        val way = radius * Math.atan2(between.z, between.x)
        assert(Math.abs(Math.hypot(between.x, between.z) - radius) < 0.011, s"$between")
        if (way > 0.6 && way < metres - 0.1) assert(Math.abs(a.opacity + (b.opacity - a.opacity) * share - strengthAt(way)) < 0.02, s"$way")
      }
    }
  }

  deviceTest("whatever way it goes, no edge is far from it: back, on the spot, in small circles, with a normal that turns") {
    val random = new Random(1)
    val ways = Seq[(String, Double => Pga3dPoint)](
      "back and forth" -> (way => Pga3dPoint(0, 0, 2 * Math.sin(way))),
      "a corner" -> (way => if (way < 5) Pga3dPoint(way, 0, 0) else Pga3dPoint(5, 0, way - 5)),
      "trembling" -> (way => Pga3dPoint(0.02 * random.nextGaussian(), 0, 0.02 * random.nextGaussian())),
      "small circles" -> (way => bend(radius = 0.15)(way)),
      "a wild way" -> (way => Pga3dPoint(way + 0.3 * random.nextDouble(), 0.2 * random.nextDouble(), random.nextDouble())))
    for ((name, at) <- ways) withTracks(bright(), metres = 400) { (_, tracks) =>
      val source = tracks.source()
      val places = for (i <- 0 to 400) yield {
        val place = at(0.05 * i)
        source.touch(place, Pga3dVector(random.nextGaussian(), 10, random.nextGaussian()), 0.2, 1)
        tracks.advance(0)
        place
      }
      for (piece <- shown(tracks); edge <- edges(piece)) {
        assert(places.exists(place => (edge.middle - place).norm < 0.06), s"$name: $edge")
        assert(edge.width < 0.3, s"$name: $edge")
      }
    }
  }

  deviceTest("a strip looks up and stays wide in a corner of 90 degrees and in one of 135") {
    withTracks(bright()) { (_, tracks) =>
      slide(tracks, tracks.source(), metres = 12, step = 0.11)(way => if (way < 5) Pga3dPoint(way, 0, 0) else if (way < 8) Pga3dPoint(5, 0, way - 5) else Pga3dPoint(5 - (way - 8), 0, 3 - (way - 8)))
      for (strip <- shown(tracks).map(edges); (a, b) <- strip.zip(strip.drop(1)); if (a.middle - b.middle).norm > 0.01) {
        val way = (b.middle - a.middle).normalizedByNorm
        for (edge <- Seq(a, b)) assert(Pga3dVector.crossRightHanded(way, edge.left - edge.right).y > 0.85 * 0.2, s"$a, $b")
      }
    }
  }

  deviceTest("a wheel that goes back leaves its track up to where it turned") {
    for (farthest <- Seq(5.15, 5.3, 5.45)) withTracks(bright()) { (_, tracks) =>
      slide(tracks, tracks.source(), metres = farthest + 3, step = 0.05)(way => straight(farthest - Math.abs(farthest - way)))
      assert(Math.abs(shown(tracks).flatMap(edges).filter(_.opacity > 0.9).map(_.middle.z).max - farthest) < 0.051, s"$farthest")
    }
  }

  deviceTest("the oldest thin out little by little and go, and there are never more than were asked for") {
    withTracks(bright(), metres = 160) { (_, tracks) =>
      val source = tracks.source()
      var before = Map[Double, Double]()
      for (i <- 0 until 2000) {
        val way = 0.25 * i
        source.touch(straight(way), up, 0.2, 1)
        tracks.advance(1.0 / 60)
        val strips = shown(tracks).flatMap(edges)
        val now = strips.filter(_.opacity > 0).groupBy(_.middle.z).view.mapValues(_.map(_.opacity).max).toMap
        assert(now.isEmpty || now.keys.max - now.keys.min < 175)
        if (way > 200) assert(now.keys.max - now.keys.min > 120)
        for ((z, opacity) <- before; if z < way - 5) assert(now.getOrElse(z, 0.0) > opacity - 0.5, s"$z at $way")
        before = now
      }
    }
  }

  deviceTest("what dries is gone after its seconds, and the source goes on with a new strip") {
    withTracks(bright().copy(seconds = 5)) { (_, tracks) =>
      val source = tracks.source()
      slide(tracks, source, metres = 10, step = 0.2)(straight)
      val opacities = for (_ <- 0 until 60) yield {
        tracks.advance(0.1)
        shown(tracks).flatMap(edges).map(_.opacity).maxOption.getOrElse(0.0)
      }
      assert(opacities.head > 0.9 && opacities(25) > 0.4 && opacities(25) < 0.6 && opacities.last == 0)
      assert(shown(tracks).isEmpty)
      slide(tracks, source, metres = 3, step = 0.2)(way => straight(10 + way))
      assert(shown(tracks).flatMap(edges).exists(_.opacity > 0.9))
    }
  }

  deviceTest("a new stroke beside a dry one does not bring it back, and a slow wheel leaves a track that dries from its beginning") {
    withTracks(bright().copy(seconds = 10)) { (_, tracks) =>
      val source = tracks.source()
      slide(tracks, source, metres = 3, step = 0.2)(straight)
      source.touch(straight(3), up, 0.2, 0)
      for (_ <- 0 until 80) tracks.advance(0.1)
      slide(tracks, source, metres = 3, step = 0.2)(way => straight(5 + way))
      assert(shown(tracks).size == 1)
      val (old, fresh) = shown(tracks).flatMap(edges).partition(_.middle.z < 3.1)
      assert(old.map(_.opacity).max < 0.25 && fresh.map(_.opacity).max > 0.95)

      tracks.clear()
      for (i <- 0 until 90) {
        source.touch(straight(100 + 0.1 * i), up, 0.2, 1)
        tracks.advance(0.1)
      }
      val opacities = shown(tracks).flatMap(edges).filter(edge => edge.middle.z > 101 && edge.middle.z < 108.4).map(_.opacity)
      assert(opacities.zip(opacities.drop(1)).forall((a, b) => b >= a - 0.01) && opacities.head < 0.3 && opacities.last > 0.85, s"$opacities")
    }
  }

  deviceTest("of four wheels that slide on and on, strips grow thin without steps where their pieces meet") {
    withTracks(bright(), metres = 1500) { (_, tracks) =>
      val sources = Seq.fill(4)(tracks.source())
      for (i <- 0 until 2000) {
        for ((source, k) <- sources.zipWithIndex) source.touch(Pga3dPoint(k, 0, 0.3 * i), up, 0.2, 1)
        tracks.advance(1.0 / 60)
      }
      for (k <- 0 until 4) {
        val strip = shown(tracks).flatMap(edges).filter(edge => Math.abs(edge.middle.x - k) < 0.1 && edge.middle.z < 598).sortBy(_.middle.z)
        val steps = strip.zip(strip.drop(1)).map((a, b) => Math.abs(a.opacity - b.opacity))
        assert(strip.exists(_.opacity < 0.3) && strip.exists(_.opacity > 0.99))
        assert(steps.max < 0.05, s"${steps.max}")
      }
    }
  }

  deviceTest("a clean ground has no tracks, and a wheel that slides on leaves new ones") {
    withTracks(bright()) { (_, tracks) =>
      val source = tracks.source()
      slide(tracks, source, metres = 30, step = 0.2)(straight)
      tracks.clear()
      tracks.advance(0)
      assert(shown(tracks).isEmpty)
      slide(tracks, source, metres = 5, step = 0.2)(way => straight(30 + way))
      assert(shown(tracks).flatMap(edges).forall(_.middle.z >= 30))
      assert(shown(tracks).nonEmpty)
    }
  }

  deviceTest("a slide that a clean ground has cut goes on from where the wheel is, not from where the slide began") {
    withTracks(bright()) { (_, tracks) =>
      val source = tracks.source()
      source.touch(straight(0), up, width = 0.2, strength = 0)
      slide(tracks, source, metres = 0.6, step = 0.1)(way => straight(0.1 + way))
      tracks.clear()
      slide(tracks, source, metres = 3, step = 0.1)(way => straight(0.8 + way))
      assert(shown(tracks).nonEmpty && shown(tracks).flatMap(edges).forall(_.middle.z > 0.79))
    }
  }

  deviceTest("a wheel that is put elsewhere draws no line to there") {
    withTracks(bright()) { (_, tracks) =>
      val source = tracks.source()
      slide(tracks, source, metres = 5, step = 0.2)(straight)
      slide(tracks, source, metres = 5, step = 0.2)(way => Pga3dPoint(40, 0, way))
      for (strip <- shown(tracks).map(edges); (a, b) <- strip.zip(strip.drop(1)); if (a.middle - b.middle).norm > 1) assert(a.opacity == 0 && b.opacity == 0)
      assert(shown(tracks).flatMap(edges).exists(edge => edge.opacity == 1 && edge.middle.x == 40))
    }
  }

  displaysTest("on three displays no pixel of a track in the plane of the road is lost from 3 to 200 metres away") {
    withTracks(bright(), metres = 400) { (scene, tracks) =>
      for (x <- ArraySeq(-0.8, 0.8)) slide(tracks, tracks.source(), metres = 197, step = 0.4)(way => Pga3dPoint(x + 0.03 * way, 0, 3 + way))
      val viewpoint = TestCameras.cockpit(Placement.at(0, 1.2, 0).pose, width = 640, height = 400)
      val alone = drawn(scene, viewpoint)
      road(scene)
      val seen = drawn(scene, viewpoint)
      val covered = alone.all.filter(alone.nits(_, _).r > 0)
      assert(covered.size > 1500)
      assert(covered.forall((x, y) => seen.nits(x, y).r == alone.nits(x, y).r))
    }
  }

  deviceTest("rubber darkens the road from the side of the sun, shines against a low one, and strips over each other come to the colour of rubber and not to black") {
    def shares(sun: Pga3dVector, strips: Int*): Seq[Double] = {
      val environment = new PlainEnvironment(Radiance(3000, 3500, 4000), Radiance(800, 800, 800), DirectionalLight(sun.normalizedByNorm, Illuminance(60_000, 56_000, 50_000)))
      val viewpoint = watching(Pga3dPoint(0, 0.6, -4), Pga3dPoint(0, 0, 0), 200, 200, fovY = 0.3)
      withTracks(TrackKind.rubber, environment = environment) { (scene, tracks) =>
        road(scene)
        val bare = middle(drawn(scene, viewpoint), half = 6)
        val source = tracks.source()
        var count = 0
        for (strip <- strips) yield {
          while (count < strip) {
            slide(tracks, source, metres = 6, step = 0.3, width = 2)(way => straight(way - 3))
            source.lift()
            count += 1
          }
          tracks.advance(0)
          middle(drawn(scene, viewpoint), half = 6) / bare
        }
      }
    }

    val Seq(one, three, ten) = shares(sun = Pga3dVector(0.6, 0.6, -0.5), 1, 3, 10): @unchecked
    assert(one < 0.75 && three < one && ten <= three + 0.01, s"$one, $three, $ten")
    assert(one - three < 0.4 && ten > 0.1, s"$one, $three, $ten")
    val Seq(shining) = shares(sun = Pga3dVector(0, 0.15, 1), 1): @unchecked
    assert(shining > 1.1, s"$shining")
  }

  deviceTest("each kind of the library is seen on a road, and none of them the same") {
    val environment = daylight
    val viewpoint = watching(Pga3dPoint(0, 1.2, -3), Pga3dPoint(0, 0, 0), 200, 200, fovY = 0.4)
    val pictures = for (kind <- Seq(null, TrackKind.rubber, TrackKind.dust, TrackKind.wet)) yield withScene(environment, new OneVersion(0)) { scene =>
      road(scene)
      val tracks = new GroundTracks(scene, if (kind == null) TrackKind.rubber else kind, 100)
      if (kind != null) slide(tracks, tracks.source(), metres = 6, step = 0.3, width = 0.4)(way => straight(way - 3))
      try drawn(scene, viewpoint) finally tracks.close()
    }
    for (Seq(a, b) <- pictures.combinations(2)) assert(differing(a, b).size > 2000)
  }

  deviceTest("what cannot be a track is refused by name") {
    withTracks(bright()) { (scene, tracks) =>
      val source = tracks.source()
      val zero = Pga3dPoint(0, 0, 0)
      for ((place, normal, width, strength) <- Seq((Pga3dPoint(Double.NaN, 0, 0), up, 0.2, 1.0), (zero, up * 0, 0.2, 1.0), (zero, up, -0.2, 1.0), (zero, up, 0.2, Double.NaN))) {
        assert(intercept[IllegalArgumentException](source.touch(place, normal, width, strength)).getMessage.nn.contains("a track at"))
      }
      source.close()
      intercept[IllegalStateException](source.touch(zero, up, 0.2, 1))
      assert(intercept[IllegalArgumentException](new GroundTracks(scene, TrackKind.rubber, metres = 0)).getMessage.nn.contains("0.0 metres"))
      assert(intercept[IllegalArgumentException](TrackKind(Material("paint"))).getMessage.nn.contains("Marking"))
    }
  }
}
