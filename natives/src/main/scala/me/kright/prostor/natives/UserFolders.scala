package me.kright.prostor.natives

import java.nio.file.Path

/** Where a program keeps files of its user: by the variables of XDG on Linux, in `AppData` on Windows. A folder may be not there yet.
 *
 * @param program the name of its folder in each of these places: programs of one name share their files */
final class UserFolders(val program: String) {
  /** what the program would make again: `~/.cache/<program>`, on Windows `%LOCALAPPDATA%\<program>` */
  val cache: Path = of("XDG_CACHE_HOME", ".cache")

  /** what it cannot make again and nobody would copy to another machine, as a list of recent files: `~/.local/state/<program>`, on Windows the folder of [[cache]] */
  val state: Path = of("XDG_STATE_HOME", ".local/state")

  /** what the user has told it, as settings: `~/.config/<program>`, on Windows `%APPDATA%\<program>` */
  val config: Path = of("XDG_CONFIG_HOME", ".config", isRoaming = true)

  private def of(name: String, usual: String, isRoaming: Boolean = false): Path = {
    val isWindows = System.getProperty("os.name").nn.startsWith("Windows")
    UserFolders.folderOfUser(isWindows, name, usual, System.getenv(_), System.getProperty("user.home").nn, isRoaming).resolve(program)
  }
}


object UserFolders {
  /** those of the engine, common to all programs made with it: natives and prepared models are the same for each */
  val ofEngine: UserFolders = new UserFolders("prostor")

  /** @param name      of the variable of XDG
   *  @param usual     from the home, without that variable
   *  @param variable  of the environment; null for none
   *  @param isRoaming on Windows: whether it goes with the user to another machine */
  private[natives] def folderOfUser(isWindows: Boolean, name: String, usual: String, variable: String => String | Null, home: String, isRoaming: Boolean = false): Path = {
    val named = variable(if (!isWindows) name else if (isRoaming) "APPDATA" else "LOCALAPPDATA")
    // by the rule of XDG a path that is not absolute is passed over
    if (named != null && Path.of(named).isAbsolute) Path.of(named)
    else if (isWindows) Path.of(home, "AppData", if (isRoaming) "Roaming" else "Local")
    else Path.of(home, usual)
  }
}
