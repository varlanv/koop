This document is written by LLMs (Claude Fable 5.2 and Claude Sonnet 5.6). It lists what is decided for koop, what
works today, and what is still open.

## What koop is

A build tool for Kotlin/JVM apps. It replaces Gradle for projects that only need to produce runnable apps.
The first real target is `klab`.

## Decided

### Scope

- koop bundles its tools: kotlinc, test runner, JMH, formatter, linter, R8, jlink. Tool versions change only together
  with koop.
- No package management. Jar files a project needs are placed in the project by hand.
- Projects get very few JVM and compiler options. Flags come from koop.
- Parts of `klab` `lang` and `build-mode` become a second standard library that every project sees.
- `koop dist <app>` produces a ready to ship directory. It will use jlink.
- Formatter and linter is `wrasse`, embedded into koop (not built yet).
- koop is written in Kotlin and builds itself. `java Bootstrap.java` builds the first koop with plain kotlinc. Gradle
  is not used anywhere.
- koop builds itself with an older koop: `koop.sh` in the koop repository is pinned to an older commit, and
  `./koop.sh build` builds the current sources. The first pin is made after a push; until then the version in the
  scripts is empty.

### Platforms

- koop has to work on Windows, macOS and Linux, on x64 and arm64.
- The JDK is Azul Zulu 27 (27.0.1.1) on all six platforms, for the install and for koop itself. Temurin has no JDK 27
  release for macOS x64 and Windows arm64.
- koop itself does not call tools of the operating system. Only the install does: `koop.sh` and `koop.bat` call
  `curl`, `tar` and a checksum tool, and `Bootstrap.java` calls `tar` to unpack a JDK. Windows, macOS and Linux have
  these tools.
- Paths inside cache keys and jar files always use `/`.
- Everything koop keeps outside a workspace is in `~/.koop` on every OS: cache, daemon socket, lock, pid and log.
- The daemon leaves the terminal by itself: it calls `setsid` through the foreign function API on Linux and macOS,
  and is started with `javaw.exe` on Windows.
- `dist` writes both `bin/<app>` and `bin/<app>.bat`.
- On any other OS koop stops with a message. Code that differs per OS lists every OS without a default branch, so a
  new OS does not compile until each such place handles it.
- If the daemon cannot leave the terminal session, it does not start.
- So far koop was run only on Linux x64. The `.bat` scripts were never run.

### Install

- A project holds `koop.sh` and `koop.bat` in its root. There are no other install files.
- The koop version is a full git commit hash (40 lower-case hex characters). There are no releases for now, koop is
  taken from master.
- The scripts hold the koop version, the download address, and the JDK used for the install with its checksums. The
  address is `https://github.com/varlanv/koop` by default.
- Everything of koop is fetched below the address: `raw/<commit>/Bootstrap.java`, `archive/<commit>.zip` (koop sources
  below one top directory, which is stripped) and `info/refs?service=git-upload-pack` (to find the latest commit of
  master).
- `Bootstrap.java` and the sources have no checksums, the commit hash replaces them. The JDK and the Kotlin jars have
  fixed checksums.
- A script first looks for `~/.koop/versions/<commit>/ready`. If it is there, the script only starts that koop.
- Otherwise the script downloads the JDK into `~/.koop/jdks/<release>` if it is not there, downloads `Bootstrap.java`
  of that commit, and runs `java -Dkoop.home=<koop home> Bootstrap.java <commit> <address>`.
- `Bootstrap.java` does everything else, the same way on every OS: it downloads the sources, downloads the JDK that
  this koop version runs on if it is not there yet, downloads the Kotlin jars, compiles koop, creates an AOT cache for
  the client and writes the launch scripts.
- The JDK in the scripts and the JDK in `Bootstrap.java` can be different releases. When they are the same release,
  it is downloaded once.
- The install JDK is a full JDK, not a JRE. A JRE cannot run a `.java` file.
- One install runs at a time. `Bootstrap.java` holds a lock on `~/.koop/install.lock`.
- `koop upgrade` moves to the latest commit of master, `koop upgrade <commit>` to the given one. It needs `koop.sh` in
  the current directory or above it. It does not need `build.kts`.
- `koop upgrade` downloads `Bootstrap.java` of the target commit and runs
  `java Bootstrap.java <commit> <address> <directory>`. That installs the commit if it is missing and writes its
  `koop.sh` and `koop.bat` into the directory, with the version and the address filled in. Install and script
  rewriting are only in `Bootstrap.java`.
- `koop.bat` starts the installed `koop.bat` without `call`, because `koop upgrade` rewrites `koop.bat` while it runs.
- A new project downloads `koop.sh` from master and runs `./koop.sh upgrade`.
- `java Bootstrap.java` without arguments in the koop repository builds koop from the local sources into
  `build/bootstrap/koop`, with the JDK of koop and not with the Java that started it. It is for building from nothing,
  and it also fills `jars/` in a fresh clone.
- The koop home is `~/.koop`, or the system property `koop.home` when it is set.

### Layout

```
build.kts            marks the workspace root
jars/*.jar           jars visible to every unit, at compile time and at run time
src/apps/<app>/      app sources
src/libs/<lib>/h/    headers of a lib
src/libs/<lib>/i/    implementation of a lib
build/               koop output inside the workspace
```

koop only checks that `build.kts` exists. It does not read it yet. Visibility today:

- Headers see headers of every lib.
- Implementation of a lib sees headers of every lib. It does not see any other implementation.
- An app sees headers and implementations of every lib. It does not see other apps.
- Libs do not see apps.

### build.kts (not built yet)

- `build.kts` is real Kotlin that koop compiles and runs. It holds the visibility rules between libs:

```kts
// inside `fun build(b: Build)`
b.libs {
  val a = lib("a")
  val b = lib("b") {
    uses(a, ...)
  }
}
```

- The file keeps the `fun build(b: Build)` wrapper.
- A lib sees no other lib unless `uses` lists it. A lib directory that is not listed is a build error.
- `uses(a)` in `b` makes `a/h` visible to both `b/h` and `b/i`.
- Visibility is not transitive: if `c` uses `b` and `b` uses `a`, `c` does not see `a/h`. `c` has to list `a` itself.
- Apps are not listed. Every directory in `src/apps` is an app, and it sees all libs.
- `uses` takes values that were declared earlier, so libs cannot depend on each other in a circle.
- Headers of each lib become their own unit, instead of one unit for all headers.
- `i` sees `internal` declarations of the `h` of the same lib. kotlinc has `-Xfriend-paths` for it.
- Build modes stay debug and fast. A project can declare its own flags in `build.kts`, they become `const val`.
  `creator` of `klab` is such a flag, not a mode.

### Daemon

- One daemon per user and koop version. It serves every workspace of that version.
- Its socket, daemon lock, pid, spawn lock, log and staging directory are in `~/.koop/daemons/<name>/`. `<name>` is
  the first 12 characters of the commit, because Unix socket paths are limited to about 104 characters. It is `local`
  when the version is not a commit. A lock on `daemon.lock` makes a second daemon of the same name impossible.
- A workspace is a directory with `build.kts`. It is found from the current directory.
- One command at a time per workspace and daemon. A second command is rejected with a message that names the running
  one.
- Commands in different workspaces run in parallel.
- Parallel agents work in separate copies of the tree. Each copy is its own workspace.
- Compiler runs inside the daemon. One pool per daemon limits how many units compile at the same time over all its
  workspaces.
- Apps and tests never run inside the daemon. `koop run` gives the command line to the client, and the client starts
  the app.
- `koop stop` and `koop status` act only on the daemon of the koop version that runs them.
- `koop stop` kills the daemon by pid. It does not need a working daemon.
- When a client from another build with the same daemon name connects (two local builds), an idle daemon exits and the
  client starts a new one.
- The daemon exits after 2 hours without commands.

### Cache

- A unit is a set of source roots that is compiled by one kotlinc call.
- Units today: `h` (headers of all libs together), `i.<lib>`, `app.<app>`.
- A unit key is a hash of: Kotlin version, JDK version, unit name, compiler flags, relative paths and content of
  sources, output hashes of the units it sees, hashes of `jars/`.
- Unit output is stored in `~/.koop/units/<key>` and is used from there directly. It is shared by all
  workspaces and koop versions.
- A unit is compiled in the staging directory of the daemon and then moved into `units`.
- A unit depends on the output hash of other units, not on their sources. When a change does not change the bytes of
  the output, dependent units are not recompiled.

## Works today

- `java Bootstrap.java` in the koop repository: builds koop into `build/bootstrap/koop`.
- `koop.sh` in a project: installs koop and the JDK on the first run, then starts koop.
- `koop build [--fast]`, `koop run [--fast] <app> [args]`, `koop dist [--fast] <app>`, `koop status`, `koop stop`,
  `koop upgrade [commit]`.
- One daemon per koop version.
- koop built by `Bootstrap.java` builds koop. That koop builds koop again.
- Visibility rules of the layout are enforced by the compile classpath.
- Main class of an app is found in its class files. An app needs exactly one `main`.
- `--add-modules=jdk.incubator.vector` is added to the app command line only when class files use the vector API.
- `dist` writes `build/dist/<app>` with `lib/` and launch scripts in `bin/`. It needs a JDK 27 on `PATH` or in
  `KOOP_JDK`.
- Install and upgrade were run only against a local server with the same addresses as GitHub.

## Measurements

Laptop, 8 threads, JDK 27, Kotlin 2.5.0.

| What | Time |
|---|---|
| `hello world`, kotlinc in a new JVM | 3.6 s |
| `hello world`, kotlinc in a warm JVM | 0.3 s |
| `klab` main sources as one unit (478 files, 65k lines), new daemon | 25 s |
| same, warm daemon | 7.0 - 8.2 s, 14 s of CPU |
| `koop build` with nothing to do, inside daemon | 2 - 5 ms |
| `koop build` with nothing to do, whole command | 0.09 s |
| fresh copy of the `klab` workspace, first build | 0.10 s |

Daemon memory after `klab` builds: 2.1 GB, 1.2 GB after 50 seconds without commands.

## Open

- Incremental compilation inside a unit. Kotlin Build Tools API can do it.
- ABI hash instead of output hash, so that a change inside a function body of a lib does not recompile apps.
- Tests: directory `t`, framework, one JVM for all tests.
- JMH, R8, jlink, AOT cache.
- Every koop version downloads its own copy of the Kotlin jars (76 MB per version).
- The AOT cache is made from `koop help`. A cache made from a real build command starts 7 ms faster, but needs a
  running daemon during install.
- Embedding of `klab` `lang` and `build-mode`, including how build mode and target OS constants are generated.
- `jars/` is a temporary rule. koop itself needs it for the Kotlin compiler jars.
- Resources, assets and non-Kotlin steps (`klab` has shaders and generated asset sources).
- How Slang, Blender and font steps of `klab` run (some form of compile-time execution, to be discussed).
- Units from the cache are not compiled, so `wrasse` would not report on them.
- Compiler warnings are shown only when a unit is compiled, not when it is taken from the cache.
- The cache is never cleaned.
- Client start is a JVM start. `koop.sh build` with nothing to do takes 0.053 s with the AOT cache.
- A stuck compile cannot be cancelled. Only `koop stop` helps.
- A command that makes a copy of the workspace for an agent.
- IntelliJ support.
- On Windows a running app keeps its jar files locked, so `dist` of a running app fails with a message.
