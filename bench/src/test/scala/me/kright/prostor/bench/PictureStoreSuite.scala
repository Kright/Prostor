package me.kright.prostor.bench

import org.scalatest.funsuite.AnyFunSuiteLike

import java.nio.file.attribute.FileTime
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.Using

class PictureStoreSuite extends AnyFunSuiteLike {
  private val facts = FrameFacts(ArraySeq("triangles" -> "12", "pass a/b" -> "draws 1, bytes 40"))

  test("a picture comes back bit for bit, with its facts") {
    in { (store, _) =>
      val picture = TestPictures.picture()
      store.keep("tree", "scene", picture, facts)
      val shot = store.of("tree", "scene").nn
      assert(shot == SceneShot(picture.hash, facts))
      assert(store.picture(picture.hash).hash == picture.hash)
    }
  }

  test("what a tree has not drawn, and one never asked, are null") {
    in { (store, _) =>
      assert(store.scenesOf("tree") == null && store.of("tree", "scene") == null)
      store.keepScenes("tree", ArraySeq("a", "b"))
      assert(store.scenesOf("tree").nn == ArraySeq("a", "b"))
    }
  }

  test("over the limit old trees are forgotten with the pictures that only they have") {
    in { (store, folder) =>
      val (old, shared, last) = (TestPictures.picture(seed = 1), TestPictures.picture(seed = 2), TestPictures.picture(seed = 3))
      store.keepScenes("old", ArraySeq("a", "b"))
      store.keep("old", "a", old, facts)
      store.keep("old", "b", shared, facts)
      store.keep("new", "b", shared, facts)
      store.keep("new", "a", last, facts)
      age(folder, "old" -> 1000, "new" -> 2000)
      store.shrinkTo(bytes = 1_000_000_000)
      assert(files(folder.resolve("some-device-1.2/pictures")).size == 3)

      store.shrinkTo(bytes = 500_000)
      assert(store.of("old", "a") == null && store.of("new", "a") != null)
      assert(files(folder.resolve("some-device-1.2/pictures")) == Set(shared.hash, last.hash))
    }
  }

  test("a tree that another program reads is not forgotten, over the limit too") {
    in { (reading, folder) =>
      val ending = new PictureStore(folder, "some device, 1.2")
      val (compared, idle) = (TestPictures.picture(seed = 1), TestPictures.picture(seed = 2))
      ending.keep("compared", "a", compared, facts)
      ending.keepScenes("compared", ArraySeq("a", "b"))
      ending.keep("idle", "a", idle, facts)
      for (use <- Seq(() => reading.scenesOf("compared"), () => reading.of("compared", "a"), () => reading.of("compared", "b"))) {
        age(folder, "compared" -> 1000)
        use()
        ending.shrinkTo(bytes = 0)
        assert(reading.picture(reading.of("compared", "a").nn.picture).hash == compared.hash)
      }

      age(folder, "idle" -> 1000)
      ending.shrinkTo(bytes = 0)
      assert(reading.of("idle", "a") == null && files(folder.resolve("some-device-1.2/pictures")) == Set(compared.hash))
    }
  }

  test("an old picture that no tree has any more is as a new one when it is kept again") {
    in { (store, folder) =>
      val picture = TestPictures.picture()
      store.keep("tree", "a", picture, facts)
      age(folder)
      store.keep("tree", "a", picture, facts)
      Files.delete(folder.resolve("some-device-1.2/tree/a.txt"))
      store.shrinkTo(bytes = 0)
      assert(store.picture(picture.hash).hash == picture.hash)
    }
  }

  test("a scene whose picture is lost is to be drawn again, and hinders nobody") {
    in { (store, folder) =>
      val picture = TestPictures.picture()
      store.keep("tree", "a", picture, facts)
      Files.delete(folder.resolve(s"some-device-1.2/pictures/${picture.hash}"))
      assert(store.of("tree", "a") == null)
      store.shrinkTo(bytes = 0)
      store.keep("tree", "a", picture, facts)
      assert(store.of("tree", "a") != null)
    }
  }

  /** all pictures are old, and these trees */
  private def age(folder: Path, trees: (String, Int)*): Unit = {
    val ofDevice = folder.resolve("some-device-1.2")
    for (name <- files(ofDevice.resolve("pictures"))) Files.setLastModifiedTime(ofDevice.resolve(s"pictures/$name"), FileTime.fromMillis(1000))
    for ((tree, millis) <- trees) Files.setLastModifiedTime(ofDevice.resolve(tree), FileTime.fromMillis(millis))
  }

  private def in(body: (PictureStore, Path) => Unit): Unit = {
    val folder = Files.createTempDirectory("store")
    try body(new PictureStore(folder, "some device, 1.2"), folder)
    finally Using.resource(Files.walk(folder))(_.iterator.asScala.toArray).reverse.foreach(Files.delete(_))
  }

  private def files(folder: Path): Set[String] = Using.resource(Files.list(folder))(_.iterator.asScala.map(_.getFileName.toString).toSet)
}
