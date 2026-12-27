package me.kright.prostor.stars

import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.nio.file.{Files, Path, StandardCopyOption}
import java.time.Duration

/** Files of archives, each taken once and kept in `directory`; delete one to have it taken anew. */
final class Downloads(directory: Path) {
  private val client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build()

  def fetched(address: String): Path = {
    val name = address.split('/').last
    val file = directory.resolve(name)
    if (!Files.exists(file)) {
      Files.createDirectories(directory)
      val part = directory.resolve(s"$name.part")
      println(name)
      val request = HttpRequest.newBuilder(URI.create(address)).timeout(Duration.ofMinutes(10)).header("User-Agent", "sky-snapshot/1.0").build()
      val status = client.send(request, HttpResponse.BodyHandlers.ofFile(part)).statusCode
      if (status != 200) throw new IllegalStateException(s"$name: $status")
      Files.move(part, file, StandardCopyOption.ATOMIC_MOVE)
    }
    file
  }
}
