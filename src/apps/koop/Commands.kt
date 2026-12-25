package com.varlanv.koop

/** The words of the koop command line and other fixed names. */
object Commands {
    const val BUILD = "build"
    const val RUN = "run"
    const val DIST = "dist"
    const val STATUS = "status"
    const val STOP = "stop"
    const val UPGRADE = "upgrade"
    const val HELP = "help"
    const val HELP_FLAG = "--help"
    const val DAEMON_FLAG = "--daemon"
    const val FAST_FLAG = "--fast"
    const val FLAG_PREFIX = "--"
    const val ROOT_FILE = "build.kts"
    const val MAIN_CLASS = "com.varlanv.koop.MainKt"
    const val USAGE = """usage: koop <command>

  build [--fast]                 compile every unit of the workspace
  run [--fast] <app> [args]      build, then run the app
  dist [--fast] <app>            build, then write build/dist/<app>
  status                         show the daemon and busy workspaces
  stop                           kill the daemon
  upgrade [commit]               point koop.sh and koop.bat to the latest koop, or to that commit
"""
}
