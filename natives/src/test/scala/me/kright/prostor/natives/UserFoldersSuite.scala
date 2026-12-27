package me.kright.prostor.natives

import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Path

class UserFoldersSuite extends AnyFunSuite {
  /** absolute on Windows too */
  private def at(path: String): String = Path.of("").toAbsolutePath.getRoot.resolve(path).toString

  test("the folder is the one the system names, else the usual one of the user") {
    def cache(isWindows: Boolean, named: (String, String)*): String = UserFolders.folderOfUser(isWindows, "XDG_CACHE_HOME", ".cache", named.toMap.getOrElse(_, null), at("home/anna")).toString

    assert(cache(isWindows = false) == at("home/anna/.cache"))
    assert(cache(isWindows = false, "XDG_CACHE_HOME" -> at("caches/anna")) == at("caches/anna"))
    assert(cache(isWindows = false, "XDG_CACHE_HOME" -> "caches") == at("home/anna/.cache"))
    assert(cache(isWindows = true) == at("home/anna/AppData/Local"))
    assert(cache(isWindows = true, "LOCALAPPDATA" -> at("local/anna")) == at("local/anna"))
  }

  test("what the user has told lies among the settings of programs, on Windows among those that go with the user") {
    def config(isWindows: Boolean, named: (String, String)*): String =
      UserFolders.folderOfUser(isWindows, "XDG_CONFIG_HOME", ".config", named.toMap.getOrElse(_, null), at("home/anna"), isRoaming = true).toString

    assert(config(isWindows = false) == at("home/anna/.config") && config(isWindows = false, "XDG_CONFIG_HOME" -> at("config/anna")) == at("config/anna"))
    assert(config(isWindows = true, "LOCALAPPDATA" -> at("local/anna")) == at("home/anna/AppData/Roaming") && config(isWindows = true, "APPDATA" -> at("roaming/anna")) == at("roaming/anna"))
  }

  test("programs have folders of their own, and the engine has one for all of them") {
    val (drive, fly) = (new UserFolders("drive"), new UserFolders("fly"))
    assert(Seq(drive.cache, drive.state, drive.config).forall(_.endsWith("drive")) && drive.config.getParent.equals(fly.config.getParent))
    assert(UserFolders.ofEngine.cache.equals(drive.cache.resolveSibling("prostor")))
  }

  test("what a program cannot make again lies apart from the caches") {
    def state(named: (String, String)*): String = UserFolders.folderOfUser(isWindows = false, "XDG_STATE_HOME", ".local/state", named.toMap.getOrElse(_, null), at("home/anna")).toString

    assert(state("XDG_CACHE_HOME" -> at("caches/anna")) == at("home/anna/.local/state") && state("XDG_STATE_HOME" -> at("state/anna")) == at("state/anna"))
  }
}
