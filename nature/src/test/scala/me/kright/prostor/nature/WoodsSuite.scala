package me.kright.prostor.nature

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.{AppSettings, HeadlessRun, ProstorApp}
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.model.*
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}

import scala.collection.immutable.ArraySeq
import scala.util.Using

class WoodsSuite extends NatureTests {
  private val land = Land(Lands.hills(high = 20, seed = 3), cover = (x, z) => if (Math.hypot(x, z) < 12) 0 else 0.7)
  private val small = WoodsLook(kinds = ArraySeq(PlantKind.spruce -> 2.0, PlantKind.bush -> 1.0), end = 600)

  /** x and z of all that stands in the scene at more places than one */
  private def drawn(app: ProstorApp): Set[(Double, Double)] =
    app.scene.roots.filter(node => node.name == "spruce" || node.name == "bush").flatMap(node => (0 until node.places.size).map(i => rounded(node.places(i).pose.origin))).toSet

  /** micrometres: a pose has halves of what it is made of */
  private def rounded(place: Pga3dPoint): (Double, Double) = (Math.rint(place.x * 1e6) / 1e6, Math.rint(place.z * 1e6) / 1e6)

  private def told(woods: Woods, x: Double, z: Double, radius: Double, isLow: Boolean): Set[(Double, Double)] = {
    val found = Set.newBuilder[(Double, Double)]
    woods.near(x, z, radius)(plant => if (plant.kind.isLow == isLow) found += rounded(plant.place))
    found.result()
  }

  cardTest("what `near` tells of is what is drawn, before it is and after a way, and far away nothing is left") { card =>
    withGround(card, land, types = Woods.types) { (app, ground) =>
      val woods = new Woods(app, land, small)
      val early = told(woods, 0, 0, radius = 100, isLow = false)
      for (x <- Seq(0.0, 90.0, 1500.0)) {
        val camera = over(land, x, 0, up = 3)
        assert(app.nextFrame())
        val view = app.look(camera.pose)
        ground.follow(view)
        woods.follow(view)
        app.draw(view)
        assert(woods.isReady)
        val all = drawn(app)
        val (trees, bushes) = (told(woods, x, 0, radius = 118, isLow = false), told(woods, x, 0, radius = 16, isLow = true))
        assert(trees.size > 500 && bushes.size > 2 && trees.subsetOf(all) && bushes.subsetOf(all), s"at $x: ${trees.size} trees, ${bushes.size} bushes of ${all.size}")
        assert(all.forall((atX, atZ) => Math.hypot(atX - x, atZ) < 1100))
      }
      assert(told(woods, 0, 0, radius = 100, isLow = false) == early)
    }
  }

  cardTest("a wood whose kinds and heights go by the place is drawn as `near` tells of it, low trees as far away as tall ones") { card =>
    val low = WoodsLook(ArraySeq(PlantKind.spruce -> 1.0, PlantKind.birch -> 1.0), end = 600, shareAt = (kind, x, _, _) => if ((kind == PlantKind.birch) == (x > 0)) 1 else 0, tallAt = (_, _, _, _) => 0.5)
    val plain = Land((_, _) => 0, cover = (_, _) => 0.9)

    /** pixels of trees 0.75 of the way to the end, over a black plain */
    def afar(look: WoodsLook): Int = {
      var count = 0
      withGround(card, plain, types = Woods.types) { (app, ground) =>
        val woods = new Woods(app, plain, look)
        for (_ <- 0 until 3) {
          assert(app.nextFrame())
          val view = app.look(Placement.looking(Pga3dPoint(0, 120, 0), Pga3dPoint(0, 0, 450)).pose, zoom = 8)
          ground.follow(view)
          woods.follow(view)
          app.draw(view)
        }
        val drawn = app.scene.roots.filter(node => node.name == "spruce" || node.name == "birch").flatMap(node => (0 until node.places.size).map(i => (node.name, rounded(node.places(i).pose.origin), node.places(i).scale))).toSet
        val told = Set.newBuilder[(String, (Double, Double), Double)]
        woods.near(0, 0, radius = 100)(tree => told += ((tree.kind.name, rounded(tree.place), tree.scale)))
        assert(told.result().size > 400 && told.result().subsetOf(drawn))
        val pixels = light(app)
        count = pixels.all.count((x, y) => pixels.nits(x, y).b > 1)
      }
      count
    }

    val (small, tall) = (afar(low), afar(low.copy(tallAt = KindByPlace.one)))
    info(s"$small pixels of trees half as tall, $tall of whole ones")
    assert(small > 0.15 * tall && small < 0.8 * tall && tall > 5000)
  }

  cardTest("a wood of twice the detail is drawn as with half as large an error of all there is") { card =>
    def seen(detail: Double, lodPixels: Double): IndexedSeq[Radiance] = {
      var all = IndexedSeq.empty[Radiance]
      withGround(card, land, types = Woods.types) { (app, _) =>
        app.settings = app.settings.copy(lodPixels = lodPixels)
        val woods = new Woods(app, land, small.copy(detail = detail))
        for (_ <- 0 until 3) {
          assert(app.nextFrame())
          val view = app.look(over(land, 0, 0, up = 3).pose)
          woods.follow(view)
          app.draw(view)
        }
        val pixels = light(app)
        all = pixels.all.map((x, y) => pixels.nits(x, y))
      }
      all
    }

    val finer = seen(detail = 2, lodPixels = 1)
    assert(finer == seen(detail = 1, lodPixels = 0.5) && finer != seen(detail = 1, lodPixels = 1))
  }

  cardTest("another look is told of at once and seen when all of it is there; none and a close give back every object") { card =>
    withGround(card, land, types = Woods.types) { (app, ground) =>
      def turn(woods: Woods): Unit = {
        assert(app.nextFrame())
        val view = app.look(over(land, 0, 0, up = 3).pose)
        ground.follow(view)
        woods.follow(view)
        app.draw(view)
      }

      turn(new Woods(app, land, WoodsLook.none))
      val before = app.scene.objectsTaken
      val woods = new Woods(app, land, small)
      turn(woods)
      assert(app.scene.objectsTaken > before + 1000)
      woods.look = small.copy(seed = 9)
      val next = told(woods, 0, 0, radius = 50, isLow = false)
      turn(woods)
      assert(woods.isReady && next.subsetOf(drawn(app)))
      woods.look = WoodsLook.none
      turn(woods)
      assert(app.scene.objectsTaken == before && told(woods, 0, 0, radius = 50, isLow = false).isEmpty)
      woods.look = small
      turn(woods)
      woods.close()
      assert(app.scene.objectsTaken == before)
    }
  }

  cardTest("beside the loop squares come a few in a frame, and a wood that is closed meanwhile leaves nothing") { card =>
    val held = new HeldExecutor
    withGround(card, land, atOnce = false, executor = held, types = Woods.types) { (app, _) =>
      val woods = new Woods(app, land, small)

      def turn(): Unit = {
        assert(app.nextFrame())
        val view = app.look(over(land, 0, 0, up = 3).pose)
        woods.follow(view)
        app.draw(view)
      }

      var turns = 0
      while (drawn(app).isEmpty && turns < 1000) {
        held.runAll()
        turn()
        turns += 1
      }
      assert(!woods.isReady && told(woods, 0, 0, radius = 50, isLow = false).nonEmpty)
      while (!woods.isReady && turns < 5000) {
        held.runAll()
        turn()
        turns += 1
      }
      assert(woods.isReady)
      val other = new Woods(app, land, small.copy(seed = 8))
      held.runAll()
      turn()
      val taken = app.scene.objectsTaken
      other.close()
      held.runAll()
      turn()
      assert(app.scene.objectsTaken <= taken)
    }
  }

  test("without an app: who walks into a trunk is put to its bark, and nowhere else") {
    val woods = new WoodsPlan(land, small)
    var trunks = 0
    woods.near(0, 0, radius = 60) { plant =>
      if (!plant.kind.isLow) {
        trunks += 1
        val foot = plant.place
        val pushed = woods.push(Pga3dPoint(foot.x + 0.05, foot.y + 1, foot.z), radius = 0.3)
        assert(Math.abs(Math.hypot(pushed.x - foot.x, pushed.z - foot.z) - plant.trunkRadius - 0.3) < 1e-9 && pushed.y == foot.y + 1 && pushed.x > foot.x)
        val aside = Pga3dPoint(foot.x + plant.trunkRadius + 0.31, foot.y, foot.z)
        assert(woods.push(aside, radius = 0.3) eq aside)
        val above = foot.copy(y = foot.y + plant.height + 1)
        assert(woods.push(above) eq above)
      }
    }
    assert(trunks > 100)
  }

  private val spread = Pga3dVector(1, -1.2, 0.3).normalizedByNorm

  /** a white plain at noon with one plant, whose shadow falls beside it */
  private def plainWith[T](card: VulkanPhysicalDevice, kind: PlantKind, version: Int, eye: Placement)(ask: HdrTestPixels => T): T = {
    val sky = new PlainEnvironment(Radiance(100, 100, 100), Radiance(100, 100, 100), DirectionalLight(-spread, Illuminance(20_000, 20_000, 20_000)))
    Using.resource(new ProstorApp("test", 480, 480, new HeadlessRun(Int.MaxValue), environment = sky, types = Woods.types, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      val plain = Material("plain", baseColor = LinearColor(0.5, 0.5, 0.5), roughness = 1, specular = 0)
      app.build("plain")(Model(SolidMesh.box("plain", -200, -1, -200, 200, 0, 200), plain))
      val plant = app.build("plant")(Plants.model(kind))
      app.scene.fixVersion(plant.root, version)
      for (_ <- 0 until 4) {
        assert(app.nextFrame())
        app.draw(app.look(eye.pose))
      }
      ask(light(app))
    }
  }

  private def isGrey(seen: Radiance): Boolean = Math.abs(seen.r / seen.b - 1) < 0.1

  private def shadowOf(card: VulkanPhysicalDevice, kind: PlantKind, version: Int): Double =
    plainWith(card, kind, version, Placement.looking(Pga3dPoint(8, 60, 2), Pga3dPoint(8, 0, 2.01))) { pixels =>
      val sunny = pixels.nits(5, 5).g
      pixels.all.count((x, y) => isGrey(pixels.nits(x, y)) && pixels.nits(x, y).g < 0.6 * sunny).toDouble
    }

  cardTest("a far plant, one picture, throws the shadow that it throws near the eye") { card =>
    for (kind <- Seq(PlantKind.spruce, PlantKind.oak)) {
      val (near, far) = (shadowOf(card, kind, version = 0), shadowOf(card, kind, version = 3))
      info(f"${kind.name}: $near%.0f pixels near, $far%.0f afar")
      assert(near > 500 && far / near > 0.75 && far / near < 1.35)
    }
  }

  cardTest("a far plant, one picture, covers as much and is as light as it is near the eye") { card =>
    def seen(kind: PlantKind, version: Int, side: Double): (Int, Double) =
      plainWith(card, kind, version, Placement.looking(Pga3dPoint(side * 60, 25, side * 40), Pga3dPoint(0, 0.5 * kind.height, 0))) { pixels =>
        val greens = pixels.all.map((x, y) => pixels.nits(x, y)).filterNot(isGrey).map(_.g)
        (greens.size, greens.sum / greens.size)
      }

    for ((kind, _) <- WoodsLook.mixed if kind.height > 8; (side, from) <- Seq(-1.0 -> "from the sun", 1.0 -> "against it")) {
      val ((nearSize, nearLight), (farSize, farLight)) = (seen(kind, version = 1, side), seen(kind, version = 3, side))
      info(f"${kind.name} $from: ${farSize.toDouble / nearSize}%.2f of the pixels, ${farLight / nearLight}%.2f of the light")
      if (kind != PlantKind.dead) assert(farSize > 0.8 * nearSize && farSize < 1.4 * nearSize && farLight > 0.4 * nearLight && farLight < 1.8 * nearLight)
    }
  }

  cardTest("told of the ground, a wood is dark inside and as light as before from above") { card =>
    val deep = Land((_, _) => 20, cover = (_, _) => 1)

    def shine(isTold: Boolean, up: Double, pitch: Double): Double = {
      var sum = 0.0
      withGround(card, deep, types = Woods.types) { (app, ground) =>
        val woods = new Woods(app, deep, small.copy(kinds = ArraySeq(PlantKind.oak -> 1.0)), ground = if (isTold) ground.windows else null)
        for (_ <- 0 until 3) {
          assert(app.nextFrame())
          val view = app.look(over(deep, 0, 0, up, pitch = pitch).pose)
          ground.follow(view)
          woods.follow(view)
          app.draw(view)
        }
        val pixels = light(app)
        // what is no sky
        sum = pixels.all.map((x, y) => pixels.nits(x, y).b).filter(_ < 0.5 * blue).sum
      }
      sum
    }

    val inside = shine(isTold = true, up = 1.8, pitch = 0) / shine(isTold = false, up = 1.8, pitch = 0)
    val above = shine(isTold = true, up = 60, pitch = -1.2) / shine(isTold = false, up = 60, pitch = -1.2)
    info(f"$inside%.2f of the light inside, $above%.2f from above")
    assert(inside < 0.7 && above > 0.75 && above < 1.01)
  }

  private val slope = Land((_, z) => 0.12 * z, cover = (_, _) => 0.95)

  /** what is seen from 250 m up of a wooded slope around `z`, in a zoom */
  private def slopeAt(app: ProstorApp, ground: Ground, woods: Woods | Null, z: Double): IndexedSeq[Radiance] = {
    var frames = 0
    while (frames < 4 || (woods != null && !woods.isReady)) {
      assert(app.nextFrame() && frames < 100)
      val view = app.look(Placement.looking(Pga3dPoint(0, 250, 0), Pga3dPoint(0, slope.height(0, z), z)).pose, zoom = 12)
      ground.follow(view)
      if (woods != null) woods.follow(view)
      app.draw(view)
      frames += 1
    }
    val pixels = light(app)
    pixels.all.map((x, y) => pixels.nits(x, y))
  }

  private def withSlope(card: VulkanPhysicalDevice, sky: PlainEnvironment)(body: (ProstorApp, Ground) => Unit): Unit = {
    Using.resource(new ProstorApp("test", 320, 180, new HeadlessRun(Int.MaxValue), environment = sky, types = Ground.types ++ Woods.types, startWith = _.nearest(AppSettings(border = 0)),
      validation = VulkanValidation.Core, card = sameAs(card))) { app =>
      body(app, new Ground(app, slope))
    }
  }

  private def daylight(towardsSun: Pga3dVector): PlainEnvironment =
    new PlainEnvironment(Radiance(4000, 4000, 4000), Radiance(400, 400, 400), DirectionalLight(towardsSun.normalizedByNorm, Illuminance(60_000, 60_000, 60_000)))

  private def mean(seen: IndexedSeq[Radiance]): LinearColor = LinearColor(seen.map(_.r).sum / seen.size, seen.map(_.g).sum / seen.size, seen.map(_.b).sum / seen.size)

  /** the light a bit behind the end of the trees by that a bit before it, for each sun */
  private def overTheEnd(card: VulkanPhysicalDevice, kinds: ArraySeq[(PlantKind, Double)], suns: ArraySeq[Pga3dVector], isTold: Boolean = true, shareAt: KindByPlace = KindByPlace.needlesAbove): ArraySeq[LinearColor] = {
    val sky = daylight(suns(0))
    val ratios = ArraySeq.newBuilder[LinearColor]
    withSlope(card, sky) { (app, ground) =>
      val woods = new Woods(app, slope, WoodsLook(kinds, end = 1000, shareAt = shareAt), ground = if (isTold) ground.windows else null)
      for (towards <- suns) {
        sky.sun = daylight(towards).sun
        val (before, behind) = (mean(slopeAt(app, ground, woods, z = 750)), mean(slopeAt(app, ground, woods, z = 1100)))
        ratios += LinearColor(behind.r / before.r, behind.g / before.g, behind.b / before.b)
      }
    }
    ratios.result()
  }

  cardTest("behind the end of its trees a wooded slope has about the light and the colour that it has before it, by a high and by a low sun") { card =>
    val suns = ArraySeq("high" -> Pga3dVector(0.5, 1.5, -0.5), "low, from the back" -> Pga3dVector(0.2, 0.25, -1), "low, from the side" -> Pga3dVector(1, 0.25, 0), "low, against the eye" -> Pga3dVector(0.2, 0.25, 1))
    for ((name, kinds, most) <- ArraySeq(("mixed", WoodsLook.mixed, 1.4), ("birch", ArraySeq(PlantKind.birch -> 1.0), 1.5), ("spruce", ArraySeq(PlantKind.spruce -> 1.0), 1.5));
         ((from, _), ratio) <- suns.zip(overTheEnd(card, kinds, suns.map(_._2)))) {
      info(f"$name, the sun $from: ${ratio.r}%.2f ${ratio.g}%.2f ${ratio.b}%.2f")
      assert(ratio.g > 0.75 && ratio.g < most && Math.abs(ratio.r / ratio.g - 1) < 0.2 && Math.abs(ratio.b / ratio.g - 1) < 0.45)
    }
    val untold = overTheEnd(card, WoodsLook.mixed, suns.take(1).map(_._2), isTold = false)(0)
    info(f"a ground that is told of no wood: ${untold.r}%.2f ${untold.g}%.2f ${untold.b}%.2f")
    assert(untold.g > 1.4 && untold.r / untold.g > 1.25)
  }

  cardTest("behind the end of the trees each belt has the colour of its own kinds, and not the mean of the look") { card =>
    val suns = ArraySeq(Pga3dVector(0.5, 1.5, -0.5), Pga3dVector(1, 0.25, 0))
    val kinds = ArraySeq(PlantKind.spruce -> 1.0, PlantKind.birch -> 1.0)
    for (kind <- kinds.map(_._1); (alone, ofBelt) <- overTheEnd(card, ArraySeq(kind -> 1.0), suns).zip(overTheEnd(card, kinds, suns, shareAt = (of, _, _, _) => if (of == kind) 1 else 0))) {
      info(s"${kind.name}: $ofBelt, alone $alone")
      assert(Math.abs(ofBelt.g / alone.g - 1) < 0.06 && Math.abs(ofBelt.r / alone.r - 1) < 0.06)
    }
  }

  cardTest("far ground follows the look of the wood, and without a wood it is what it was, to the bit") { card =>
    withSlope(card, daylight(Pga3dVector(0.5, 1.5, -0.5))) { (app, ground) =>
      val bare = slopeAt(app, ground, null, z = 1000)
      val look = WoodsLook(ArraySeq(PlantKind.spruce -> 1.0), end = 300)
      val woods = new Woods(app, slope, look, ground = ground.windows)
      val spruce = mean(slopeAt(app, ground, woods, z = 1000))
      woods.look = look.copy(kinds = ArraySeq(PlantKind.birch -> 1.0))
      val birch = mean(slopeAt(app, ground, woods, z = 1000))
      info(s"bare ${mean(bare)}, spruce $spruce, birch $birch")
      assert(birch.g > 1.2 * spruce.g && mean(bare).r > 1.5 * birch.r)

      val halves = look.copy(kinds = ArraySeq(PlantKind.birch -> 1.0, PlantKind.spruce -> 1.0), shareAt = (kind, x, _, _) => if ((kind == PlantKind.birch) == (x > 0)) 1 else 0)
      woods.look = halves
      val both = mean(slopeAt(app, ground, woods, z = 1000))
      assert(both.g > 1.05 * spruce.g && both.g < 0.95 * birch.g)
      woods.look = halves.copy(shareAt = (_, _, _, _) => 0)
      assert(mean(slopeAt(app, ground, woods, z = 1000)).r > 1.4 * birch.r)

      for (empty <- ArraySeq(WoodsLook.none, look.copy(kinds = ArraySeq(PlantKind.bush -> 1.0)))) {
        woods.look = empty
        assert(slopeAt(app, ground, woods, z = 1000) == bare)
      }
      woods.look = look
      assert(slopeAt(app, ground, woods, z = 1000) != bare)
      woods.close()
      assert(slopeAt(app, ground, null, z = 1000) == bare)
    }
  }

  cardTest("with rays a wood is drawn, near and far, and nothing complains") { card =>
    withGround(card, land, types = Woods.types ++ Stones.types, hasRays = true) { (app, ground) =>
      val woods = new Woods(app, land, small, ground = ground.windows)
      val stones = new Stones(app, land, ground = ground.windows)
      for (_ <- 0 until 6) {
        assert(app.nextFrame())
        val view = app.look(over(land, 0, 0, up = 3).pose)
        ground.follow(view)
        woods.follow(view)
        stones.follow(view)
        app.draw(view)
      }
      assert(woods.isReady && stones.isReady && app.counts.toString.contains("plant"))
    }
  }

  cardTest("stones lie where `near` says, none on a road, none by the look without any") { card =>
    val rocky = Land((_, _) => 250, cover = (_, _) => 0).withRoads(Road.dirt(Array(Pga3dPoint(-300, 0, 0), Pga3dPoint(300, 0, 0))))
    withGround(card, rocky, types = Stones.types) { (app, ground) =>
      val stones = new Stones(app, rocky)
      assert(app.nextFrame())
      val view = app.look(over(rocky, 0, 30, up = 2).pose)
      ground.follow(view)
      stones.follow(view)
      app.draw(view)
      val lying = app.scene.roots.filter(_.name.startsWith("stone")).flatMap(node => (0 until node.places.size).map(i => rounded(node.places(i).pose.origin))).toSet
      var count = 0
      stones.near(0, 0, radius = 200) { stone =>
        count += 1
        assert(lying(rounded(stone.place)) && Math.abs(stone.place.z) > 3 && stone.radius > 0.1 && stone.radius < 3.5)
      }
      assert(stones.isReady && count > 200, s"$count stones")
      val none = new Stones(app, rocky, StonesLook.none)
      none.near(0, 0, radius = 200)(_ => count = -1)
      assert(none.isReady && count > 0)
    }
  }
}
