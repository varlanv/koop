This document is written by an LLM (Claude Fable 5.2). It lists what is decided for koop, what works today, and what
is still open.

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
- koop is written in Kotlin and builds itself. `java Bootstrap.java` builds the first koop with plain kotlinc. Gradle
  is not used anywhere.

### Platforms

- koop has to work on Windows, macOS and Linux, on x64 and arm64.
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
- The scripts hold the koop version, the download address, the checksums of `Bootstrap.java` and of the sources, and
  the JDK used for the install with its checksums.
- A script first looks for `~/.koop/versions/<version>/ready`. If it is there, the script only starts that koop.
- Otherwise the script downloads the JDK into `~/.koop/jdks/<release>` and `Bootstrap.java` of that koop version,
  checks both checksums, and runs `java Bootstrap.java <version> <address> <sources checksum> <koop home>`.
- `Bootstrap.java` does everything else, the same way on every OS: it downloads `koop.zip` and checks it, downloads
  the JDK that this koop version runs on if it is not there yet, downloads the Kotlin jars with fixed checksums,
  compiles koop, creates an AOT cache for the client and writes the launch scripts.
- The JDK in the scripts and the JDK in `Bootstrap.java` can be different releases. When they are the same release,
  it is downloaded once.
- The install JDK is a full JDK, not a JRE. A JRE cannot run a `.java` file.
- A release is two files at `<address>/<version>/`: `Bootstrap.java` and `koop.zip` (koop sources, no top directory)
  is all that is read. This is the layout of GitHub release assets.
- One install runs at a time. `Bootstrap.java` holds a lock on `~/.koop/install.lock`.
- `koop upgrade <version>` installs that version with its `Bootstrap.java` and rewrites `koop.sh` and `koop.bat` of
  the workspace. The scripts are taken from the new version, and the version, address and checksums are written
  into them.
- `java Bootstrap.java` without arguments in the koop repository builds koop from the local sources into
  `build/bootstrap/koop`.

### Layout

```
koop.json            marks the workspace root
jars/*.jar           jars visible to every unit, at compile time and at run time
src/apps/<app>/      app sources
src/libs/<lib>/h/    headers of a lib
src/libs/<lib>/i/    implementation of a lib
build/               koop output inside the workspace
```

- Headers see headers of every lib.
- Implementation of a lib sees headers of every lib. It does not see any other implementation.
- An app sees headers and implementations of every lib. It does not see other apps.
- Libs do not see apps.
- Extra rules between libs will live in one place for the whole workspace, not per lib.

### Daemon

- One daemon per user. It serves every workspace. A lock on `daemon.lock` makes a second daemon impossible.
- A workspace is a directory with `koop.json`. It is found from the current directory.
- One command at a time per workspace. A second command is rejected with a message that names the running one.
- Commands in different workspaces run in parallel.
- Parallel agents work in separate copies of the tree. Each copy is its own workspace.
- Compiler runs inside the daemon. One pool limits how many units compile at the same time over all workspaces.
- Apps and tests never run inside the daemon. `koop run` gives the command line to the client, and the client starts
  the app.
- `koop stop` kills the daemon by pid. It does not need a working daemon.
- When a client from another koop build connects, an idle daemon exits and the client starts a new one.
- The daemon exits after 2 hours without commands.

### Cache

- A unit is a set of source roots that is compiled by one kotlinc call.
- Units today: `h` (headers of all libs together), `i.<lib>`, `app.<app>`.
- A unit key is a hash of: Kotlin version, JDK version, unit name, compiler flags, relative paths and content of
  sources, output hashes of the units it sees, hashes of `jars/`.
- Unit output is stored in `~/.koop/units/<key>` and is used from there directly. It is shared by all
  workspaces.
- A unit depends on the output hash of other units, not on their sources. When a change does not change the bytes of
  the output, dependent units are not recompiled.

## Works today

- `java Bootstrap.java` in the koop repository: builds koop into `build/bootstrap/koop`.
- `koop.sh` in a project: installs koop and the JDK on the first run, then starts koop.
- `koop build [--fast]`, `koop run [--fast] <app> [args]`, `koop dist [--fast] <app>`, `koop status`, `koop stop`,
  `koop upgrade <version>`.
- koop built by `Bootstrap.java` builds koop. That koop builds koop again.
- Visibility rules of the layout are enforced by the compile classpath.
- Main class of an app is found in its class files. An app needs exactly one `main`.
- `--add-modules=jdk.incubator.vector` is added to the app command line only when class files use the vector API.
- `dist` writes `build/dist/<app>` with `lib/` and launch scripts in `bin/`. It needs a JDK 27 on `PATH` or in
  `KOOP_JDK`.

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

- One big unit or several units. Without incremental compilation any change in headers of `klab` as one unit costs
  7 seconds.
- Incremental compilation inside a unit. Kotlin Build Tools API can do it.
- ABI hash instead of output hash, so that a change inside a function body of a lib does not recompile apps.
- `internal` declarations in `h` are not visible in `i` of the same lib, because they are different Kotlin modules.
- Content of `koop.json` and the place for rules between libs.
- Tests: directory `t`, framework, one JVM for all tests.
- Format and lint: `wrasse` or another tool.
- JMH, R8, jlink, AOT cache.
- The JDK is Temurin 27+35. Temurin 27 has no build for macOS x64 and Windows arm64.
- koop sources have no download address yet. `koop.sh` and `koop.bat` in the koop repository have empty version,
  address and checksums.
- How a project gets its first `koop.sh` and `koop.bat`, and who writes the checksums into the scripts of a release.
- Every koop version downloads its own copy of the Kotlin jars (76 MB per version).
- Projects with different koop versions share one daemon. A client of another version makes an idle daemon exit, and
  is rejected when the daemon is busy.
- The AOT cache is made from `koop help`. A cache made from a real build command starts 7 ms faster, but needs a
  running daemon during install.
- Embedding of `klab` `lang` and `build-mode`, including how build mode and target OS constants are generated.
- `jars/` is a temporary rule. koop itself needs it for the Kotlin compiler jars.
- Resources, assets and non-Kotlin steps (`klab` has shaders and generated asset sources).
- Compiler warnings are shown only when a unit is compiled, not when it is taken from the cache.
- The cache is never cleaned.
- Client start is a JVM start. `koop.sh build` with nothing to do takes 0.053 s with the AOT cache.
- A stuck compile cannot be cancelled. Only `koop stop` helps.
- A command that makes a copy of the workspace for an agent.
- IntelliJ support.
- On Windows a running app keeps its jar files locked, so `dist` of a running app fails with a message.
