package me.kright.prostor.raytracing

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{Material, MeshPart, Model, Node, Placement}
import me.kright.prostor.scene.*

import scala.collection.immutable.ArraySeq

class VersionRaysSuite extends FollowedSceneSuite {
  deviceTest("of nodes that are versions of one thing a ray meets the one that holds the greater part of the samples, one at each distance") {
    withFollowed(new OneVersion(0)) { followed =>
      val scene = followed.scene
      val versions = ArraySeq("near" -> 8, "far" -> 5).map((name, rings) => Node(name, parts = ArraySeq(MeshPart(TestShapes.sphere(rings = rings), Material(name)))))
      val count = 200
      val away = ArraySeq.tabulate(count)(i => 5.0 + 90 * i / count)
      val turns = ArraySeq.tabulate(count)(i => 2 * Math.PI * i * 0.618)
      val things = scene.add(scene.load(new Model(Node("thing", children = versions))),
        FlatArray.from(ArraySeq.tabulate(count)(i => Placement.at((away(i) + 1) * Math.sin(turns(i)), 0, (away(i) + 1) * Math.cos(turns(i)), scale = 0.2))))
      scene.lod(things, NodeLod(band = 0.2, distances = ArraySeq(50), childrenAreVersions = true))
      val viewpoint = looking(Pga3dPoint(0, 0, 0), width = 64, height = 40)
      followed.settle(viewpoint)
      val (met, _) = followed.met(viewpoint, turns.map(turn => Pga3dVector(Math.sin(turn), 0, Math.cos(turn))))

      val first = things.children.map(SceneSlots.firstOf)
      var (ofNear, ofFar) = (0, 0)
      for ((found, i) <- met.zipWithIndex) {
        val version = first.indexWhere(slot => found.thing >= slot && found.thing < slot + count)
        assert(version >= 0, s"the ray $i meets $found")
        val stand = found.thing - first(version)
        val metres = scene.ballOf(things, stand).nn
        val distance = (metres.center - viewpoint.position).norm - metres.r
        if (Math.abs(distance - 45) > 0.01) assert(version == (if (distance < 45) 0 else 1), s"the thing $stand at $distance m")
        if (version == 0) ofNear += 1 else ofFar += 1
      }
      assert(ofNear > 20 && ofFar > 20, s"$ofNear near ones and $ofFar far ones")
    }
  }
}
