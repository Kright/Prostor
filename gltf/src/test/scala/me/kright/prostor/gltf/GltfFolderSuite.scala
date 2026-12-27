package me.kright.prostor.gltf

import me.kright.prostor.model.ModelException

import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.nio.file.Files

class GltfFolderSuite extends GltfSuite {
  private val place = GltfPlace("test.gltf", "buffer 0")
  private lazy val inside = Files.createDirectories(directory.resolve("inside"))
  private lazy val folder = GltfFolder(inside)

  test("files of the folder and below it are read, percent-encoded or not, with either slash") {
    for ((name, uris) <- Vector(
      "plain.bin" -> Vector("plain.bin", "./plain.bin", "plain%2Ebin", "deep/../plain.bin"),
      "deep/er/a b+c.bin" -> Vector("deep/er/a b+c.bin", "deep/er/a%20b+c.bin", "deep%2Fer%2Fa%20b%2Bc.bin", "deep\\er\\a b+c.bin"),
      "sphère.bin" -> Vector("sphère.bin", "sph%C3%A8re.bin"))) {
      write(s"inside/$name", name.getBytes("UTF-8"))
      for (uri <- uris) {
        assert(String(folder.fetch(uri, place).toArray(JAVA_BYTE), "UTF-8") == name, uri)
      }
    }
  }

  test("a URI that leaves the folder is refused, though the file is there") {
    write("secret.bin", Array(1, 2, 3))
    for (uri <- Vector("../secret.bin", "%2e%2e/secret.bin", "..%2Fsecret.bin", "%2E%2E%2Fsecret.bin", "deep/../../secret.bin",
      "..\\secret.bin", "..%5Csecret.bin", "./../secret.bin")) {
      val message = intercept[ModelException](folder.fetch(uri, place)).getMessage.nn
      assert(message.startsWith("test.gltf: buffer 0: the URI '") && message.endsWith("' leaves the folder of the file"), uri)
    }
  }

  test("a URI that is absolute, has a scheme or is not a path is refused") {
    val problems = Vector(
      "/etc/passwd" -> "the URI '/etc/passwd' is absolute",
      "%2Fetc/passwd" -> "the URI '/etc/passwd' is absolute",
      "\\\\host\\share" -> "the URI '//host/share' is absolute",
      "file:///etc/passwd" -> "the URI 'file:///etc/passwd' has a scheme, only data: and files are read",
      "https://a.b/c.bin" -> "the URI 'https://a.b/c.bin' has a scheme, only data: and files are read",
      "C%3A/a.bin" -> "the URI 'C:/a.bin' has a scheme, only data: and files are read",
      "C:\\a.bin" -> "the URI 'C:/a.bin' has a scheme, only data: and files are read",
      "data:text/plain,abc" -> "a data URI that is not base64",
      "absent.bin" -> s"there is no file '${inside.resolve("absent.bin")}'",
      "" -> s"there is no file '$inside'")
    for ((uri, problem) <- problems) {
      assert(intercept[ModelException](folder.fetch(uri, place)).getMessage == s"test.gltf: buffer 0: $problem")
    }
    for (uri <- Vector("a%zz.bin", "a%", "a%00.bin", "data:;base64,*")) {
      assert(intercept[ModelException](folder.fetch(uri, place)).place == "buffer 0", uri)
    }
  }

  test("base64 is read from a data URI, whatever its type") {
    for (uri <- Vector("data:;base64,AQID", "data:application/gltf-buffer;base64,AQID", "DATA:image/png;base64,AQID")) {
      assert(folder.fetch(uri, place).toArray(JAVA_BYTE).sameElements(Array[Byte](1, 2, 3)), uri)
    }
  }
}
