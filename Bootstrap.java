import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLConnection;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Installs and builds koop without needing an existing koop. */
public class Bootstrap {
    private static final String MAVEN = "https://repo1.maven.org/maven2/";
    private static final String KOTLIN = "2.5.0";
    private static final String KOTLIN_GROUP = "org/jetbrains/kotlin/";
    private static final String MAIN_CLASS = "com.varlanv.koop.MainKt";
    private static final String COMPILER_CLASS = "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler";
    private static final List<String> CLIENT_FLAGS = List.of("-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC");
    private static final String JDK = "zulu27.30.201-ca-jdk27.0.1.1";
    private static final String JDK_URL = "https://cdn.azul.com/zulu/bin/";
    private static final Map<String, String> JDK_SHA256 = Map.of(
        "linux_x64", "c4d7bf4c80a21e935187ecdcb111e4b2f14e1fdd18364974fe7f7da54b12bea0",
        "linux_aarch64", "18875b92ad2535230a13175f718933f7cc0593b4affa2dab442815ec245dacbb",
        "macosx_x64", "271f8d1bb2f692bdc981799e8f251133c854cc5c1edafa80298a461bb8909dec",
        "macosx_aarch64", "1d28430a13d257248856792e0131d845cbe324145971df7c9716ec2a92ac0fca",
        "win_x64", "f5424ea36f832aa28a0441a57ffb1dfe2cd3d903802c0a36d22576b1acc430ec",
        "win_aarch64", "699459a58243a296af0d6beb03e03a58e4a3706f27ac5abd96256f0858a704b2");
    private static final String LOCAL_VERSION = "local";
    private static final String DEFAULT_URL = "https://github.com/varlanv/koop";
    private static final Pattern COMMIT = Pattern.compile("[0-9a-f]{40}");
    private static final int TIMEOUT_MILLIS = 60_000;
    private static final String STDLIB = kotlin("kotlin-stdlib");
    private static final String COMPILER = kotlin("kotlin-compiler-embeddable");
    private static final String SCRIPT_RUNTIME = kotlin("kotlin-script-runtime");
    private static final String KOTLIN_DAEMON = kotlin("kotlin-daemon-embeddable");
    private static final String OS_NAME = System.getProperty("os.name");
    private static final String OS_ARCH = System.getProperty("os.arch");
    private static final String OS = detectOs();
    private static final String ARCH = detectArch();
    private static final boolean WINDOWS = "win".equals(OS);
    private static final boolean POSIX = FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
    private static final Set<PosixFilePermission> OWNER_ONLY = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> EXECUTABLE = PosixFilePermissions.fromString("rwxr-xr-x");
    private static final Path HOME = home();
    private static final String HOME_PROPERTY_FLAG = "-Dkoop.home=" + HOME;
    private static final Path INSTALL_LOCK = HOME.resolve("install.lock");
    private static final Path VERSIONS = HOME.resolve("versions");
    private static final Path JDKS = HOME.resolve("jdks");
    private static final Path JDK_DIR = JDKS.resolve(JDK);
    private static final Path JAVA = ("macosx".equals(OS) ? JDK_DIR.resolve("Contents").resolve("Home") : JDK_DIR)
        .resolve("bin").resolve(WINDOWS ? "java.exe" : "java");
    private static final String QUOTED_JAVA = "\"" + JAVA + "\"";
    private static final String PLATFORM = OS + "_" + ARCH;
    private static final String ARCHIVE_SUFFIX = WINDOWS ? ".zip" : ".tar.gz";
    private static final String ARCHIVE_NAME = "jdk" + ARCHIVE_SUFFIX;
    private static final String ARCHIVE_URL = JDK_URL + JDK + "-" + PLATFORM + ARCHIVE_SUFFIX;
    private static final String ARCHIVE_SHA256 = JDK_SHA256.get(PLATFORM);
    private static final Path ROOT = Path.of("").toAbsolutePath();
    private static final Path ROOT_BUILD_FILE = ROOT.resolve("build.kts");
    private static final Path ROOT_BOOTSTRAP = ROOT.resolve("Bootstrap.java");
    private static final Path ROOT_JARS = ROOT.resolve("jars");
    private static final Path LOCAL_OUT = ROOT.resolve("build").resolve("bootstrap");
    private static final Path LOCAL_TOOLCHAIN = LOCAL_OUT.resolve("toolchain");
    private static final Path LOCAL_KOOP = LOCAL_OUT.resolve("koop");
    private static final Path LOCAL_BIN = LOCAL_KOOP.resolve("bin");
    private static final List<String> LOCAL_PROPERTIES =
        List.of("-Dkoop.version=" + LOCAL_VERSION, "-Dkoop.url=" + DEFAULT_URL);

    /**
     * Builds koop from local sources when there are no arguments, otherwise installs the version they name and can
     * point a project to it. Exits the process on failure.
     */
    public static void main(String[] args) throws Exception {
        boolean commitGiven = (args.length == 2 || args.length == 3) && COMMIT.matcher(args[0]).matches();
        if (args.length != 0 && !commitGiven) {
            System.err.println("usage: java Bootstrap.java [<commit> <url> [<project directory>]]");
            System.exit(2);
        }
        try {
            if (args.length == 0) {
                local();
            } else if (args.length == 2) {
                release(args[0], args[1]);
            } else {
                upgrade(args[0], args[1], Path.of(args[2]).toAbsolutePath());
            }
        } catch (IOException | UnsupportedOperationException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
    }

    private static void local() throws Exception {
        if (!Files.isRegularFile(ROOT_BUILD_FILE) || !Files.isRegularFile(ROOT_BOOTSTRAP)) {
            System.err.println("bootstrap: run it from the koop root: java Bootstrap.java");
            System.exit(2);
        }
        List<Path> jars = kotlinJars(LOCAL_TOOLCHAIN, ROOT_JARS);
        localJdk();
        install(ROOT, LOCAL_KOOP, jars, LOCAL_PROPERTIES);
        System.out.println("bootstrap: " + LOCAL_BIN);
    }

    private static Path home() {
        String property = System.getProperty("koop.home");
        Path home = property == null ? Path.of(System.getProperty("user.home"), ".koop") : Path.of(property);
        return home.toAbsolutePath();
    }

    private static FileChannel lock() throws Exception {
        if (!Files.isDirectory(HOME)) {
            Files.createDirectories(HOME);
            requireOs();
            if (!WINDOWS) {
                Files.setPosixFilePermissions(HOME, OWNER_ONLY);
            }
        }
        FileChannel channel = FileChannel.open(INSTALL_LOCK,
            StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        if (channel.tryLock() == null) {
            System.err.println("koop: another install is running, waiting");
            channel.lock();
        }
        return channel;
    }

    private static void localJdk() throws Exception {
        try (FileChannel channel = lock()) {
            Path work = Files.createTempDirectory(HOME, "work.");
            jdk(work);
            deleteTree(work);
        }
    }

    private static Path release(String version, String url) throws Exception {
        Path dir = VERSIONS.resolve(version);
        try (FileChannel channel = lock()) {
            Path ready = dir.resolve("ready");
            if (Files.isRegularFile(ready)) {
                return dir;
            }
            System.err.println("koop: installing koop " + version);
            deleteTree(dir);
            Path work = dir.resolve("work");
            Files.createDirectories(work);
            Path zip = work.resolve("koop.zip");
            download(url + "/archive/" + version + ".zip", zip);
            Path sources = work.resolve("src");
            unzip(zip, sources);
            jdk(work);
            Path lib = dir.resolve("lib");
            install(sources, dir, kotlinJars(lib, lib),
                List.of("-Dkoop.version=" + version, "-Dkoop.url=" + url, HOME_PROPERTY_FLAG));
            Path scripts = dir.resolve("scripts");
            Files.createDirectories(scripts);
            Files.copy(sources.resolve("koop.sh"), scripts.resolve("koop.sh"));
            Files.copy(sources.resolve("koop.bat"), scripts.resolve("koop.bat"));
            deleteTree(work);
            Files.createFile(ready);
            return dir;
        }
    }

    private static void upgrade(String version, String url, Path project) throws Exception {
        Path scripts = release(version, url).resolve("scripts");
        replace(project.resolve("koop.sh"),
            pinned(scripts.resolve("koop.sh"), "", "", version, url, "\n"), true);
        replace(project.resolve("koop.bat"),
            pinned(scripts.resolve("koop.bat"), "set \"", "\"", version, url.replace("%", "%%"), "\r\n"), false);
        System.err.println("koop: " + project + " now uses koop " + version);
    }

    private static String pinned(Path script, String prefix, String suffix, String version, String url, String lineEnd)
        throws Exception {
        String versionPin = prefix + "KOOP_VERSION=";
        String urlPin = prefix + "KOOP_URL=";
        StringBuilder text = new StringBuilder();
        for (String line : Files.readAllLines(script)) {
            if (line.startsWith(versionPin)) {
                text.append(versionPin).append(version).append(suffix);
            } else if (line.startsWith(urlPin)) {
                text.append(urlPin).append(url).append(suffix);
            } else {
                text.append(line);
            }
            text.append(lineEnd);
        }
        return text.toString();
    }

    private static void replace(Path file, String text, boolean executable) throws Exception {
        Path part = file.resolveSibling(file.getFileName() + ".part");
        Files.writeString(part, text);
        if (executable && POSIX) {
            Files.setPosixFilePermissions(part, EXECUTABLE);
        }
        Files.move(part, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void jdk(Path work) throws Exception {
        requireOs();
        requireArch();
        if (Files.isRegularFile(JAVA)) {
            return;
        }
        System.err.println("koop: downloading " + JDK);
        Path archive = work.resolve(ARCHIVE_NAME);
        download(ARCHIVE_URL, archive);
        verify(archive, ARCHIVE_SHA256);
        Path unpacked = work.resolve("jdk");
        Files.createDirectories(unpacked);
        run(work, List.of("tar", "-xf", archive.toString(), "-C", unpacked.toString(), "--strip-components=1"));
        deleteTree(JDK_DIR);
        Files.createDirectories(JDKS);
        Files.move(unpacked, JDK_DIR, StandardCopyOption.ATOMIC_MOVE);
    }

    private static List<Path> kotlinJars(Path stdlibDir, Path dir) throws Exception {
        Files.createDirectories(stdlibDir);
        Files.createDirectories(dir);
        List<Path> jars = new ArrayList<>();
        jars.add(fetch(stdlibDir, STDLIB,
            "6163cdd7e635d01bf9f0329f9b4e7f67bb46454497c235e82d129fee470183a7"));
        jars.add(fetch(dir, COMPILER,
            "16f389272d6bfd2a02dde9b2f5b99048de8a55ffa03877accb45ec46fba15b81"));
        jars.add(fetch(dir, SCRIPT_RUNTIME,
            "a990932c6a7e24c06da8138f1641366f3ccf6b767c79a703c893e4d198789e21"));
        jars.add(fetch(dir, KOTLIN_DAEMON,
            "68e7b6065b9270e64143b73156898182f9c167c4922ad921d5c1791872a52f8d"));
        jars.add(fetch(dir, KOTLIN_GROUP + "kotlin-reflect/1.6.10/kotlin-reflect-1.6.10.jar",
            "3277ac102ae17aad10a55abec75ff5696c8d109790396434b496e75087854203"));
        jars.add(fetch(dir,
            "org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.8.0/kotlinx-coroutines-core-jvm-1.8.0.jar",
            "9860906a1937490bf5f3b06d2f0e10ef451e65b95b269f22daf68a3d1f5065c5"));
        jars.add(fetch(dir, "org/jetbrains/annotations/13.0/annotations-13.0.jar",
            "ace2a10dc8e2d5fd34925ecac03e4988b2c0f851650c94b8cef49ba1bd111478"));
        return jars;
    }

    private static void install(Path sources, Path dir, List<Path> jars, List<String> properties)
        throws Exception {
        Path lib = dir.resolve("lib");
        Path bin = dir.resolve("bin");
        Files.createDirectories(lib);
        Files.createDirectories(bin);

        Path koopJar = lib.resolve("koop.jar");
        List<Path> installed = new ArrayList<>();
        installed.add(koopJar);
        for (Path jar : jars) {
            Path target = lib.resolve(jar.getFileName());
            if (!target.equals(jar)) {
                Files.copy(jar, target, StandardCopyOption.REPLACE_EXISTING);
            }
            installed.add(target);
        }

        System.err.println("koop: compiling koop");
        String toolClasspath = join(jars);
        Files.deleteIfExists(koopJar);
        run(sources, List.of(JAVA.toString(), "--enable-native-access=ALL-UNNAMED", "-cp", toolClasspath,
            COMPILER_CLASS, "-no-stdlib", "-no-reflect",
            "-nowarn", "-jvm-target", "27", "-cp", toolClasspath, "-d", koopJar.toString(),
            sources.resolve("src").toString()));

        List<String> flags = new ArrayList<>(CLIENT_FLAGS);
        flags.addAll(properties);
        String koopClasspath = join(installed);
        Path aotCache = dir.resolve("koop.aot");
        Files.deleteIfExists(aotCache);
        List<String> train = new ArrayList<>();
        train.add(JAVA.toString());
        train.add("-XX:AOTCacheOutput=" + aotCache);
        train.addAll(flags);
        train.addAll(List.of("-cp", koopClasspath, MAIN_CLASS, "help"));
        int trained = new ProcessBuilder(train).directory(dir.toFile()).redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor();
        if (trained == 0 && Files.isRegularFile(aotCache)) {
            flags.add("-XX:AOTCache=" + aotCache);
        } else {
            System.err.println("koop: AOT cache was not created, koop will start without it");
        }

        StringBuilder command = new StringBuilder(QUOTED_JAVA);
        for (String flag : flags) {
            command.append(" \"").append(flag).append("\"");
        }
        command.append(" -cp \"").append(koopClasspath).append("\" ").append(MAIN_CLASS);

        Path unixLauncher = bin.resolve("koop");
        Files.writeString(unixLauncher, "#!/bin/sh\nexec " + command + " \"$@\"\n");
        if (!WINDOWS) {
            Files.setPosixFilePermissions(unixLauncher, EXECUTABLE);
        }
        Files.writeString(bin.resolve("koop.bat"),
            "@echo off\r\n" + command.toString().replace("%", "%%") + " %*\r\nexit /b %ERRORLEVEL%\r\n");
    }

    private static String detectOs() {
        String name = OS_NAME.toLowerCase(Locale.ROOT);
        if (name.startsWith("linux")) {
            return "linux";
        }
        if (name.startsWith("mac") || name.startsWith("darwin")) {
            return "macosx";
        }
        if (name.startsWith("windows")) {
            return "win";
        }
        return null;
    }

    private static String detectArch() {
        String name = OS_ARCH.toLowerCase(Locale.ROOT);
        if (name.equals("amd64") || name.equals("x86_64")) {
            return "x64";
        }
        if (name.equals("aarch64") || name.equals("arm64")) {
            return "aarch64";
        }
        return null;
    }

    private static void requireOs() {
        if (OS == null) {
            throw new UnsupportedOperationException("koop: OS `" + OS_NAME + "` is not supported");
        }
    }

    private static void requireArch() {
        if (ARCH == null) {
            throw new UnsupportedOperationException("koop: CPU `" + OS_ARCH + "` is not supported");
        }
    }

    private static String kotlin(String artifact) {
        return KOTLIN_GROUP + artifact + "/" + KOTLIN + "/" + artifact + "-" + KOTLIN + ".jar";
    }

    private static Path fetch(Path dir, String mavenPath, String sha256) throws Exception {
        String name = mavenPath.substring(mavenPath.lastIndexOf('/') + 1);
        Path file = dir.resolve(name);
        if (!Files.isRegularFile(file)) {
            System.err.println("koop: downloading " + name);
            download(MAVEN + mavenPath, file);
        }
        verify(file, sha256);
        return file;
    }

    private static void download(String url, Path file) throws Exception {
        Path part = file.resolveSibling(file.getFileName() + ".part");
        try {
            URLConnection connection = URI.create(url).toURL().openConnection();
            connection.setConnectTimeout(TIMEOUT_MILLIS);
            connection.setReadTimeout(TIMEOUT_MILLIS);
            try (InputStream input = connection.getInputStream()) {
                Files.copy(input, part, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            Files.deleteIfExists(part);
            throw new IOException("koop: cannot download " + url + ": " + e.getMessage(), e);
        }
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void verify(Path file, String sha256) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        String actual = HexFormat.of().formatHex(digest.digest(Files.readAllBytes(file)));
        if (!actual.equalsIgnoreCase(sha256)) {
            Files.delete(file);
            throw new IOException("koop: wrong checksum of " + file.getFileName());
        }
    }

    private static void unzip(Path zip, Path dir) throws Exception {
        try (ZipInputStream input = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry entry = input.getNextEntry();
            while (entry != null) {
                String name = entry.getName().substring(entry.getName().indexOf('/') + 1);
                Path target = dir.resolve(name).normalize();
                if (!target.startsWith(dir)) {
                    throw new IOException("koop: bad path in " + zip.getFileName() + ": " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
                }
                entry = input.getNextEntry();
            }
        }
    }

    private static void deleteTree(Path dir) throws Exception {
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    private static String join(List<Path> paths) {
        List<String> names = new ArrayList<>();
        for (Path path : paths) {
            names.add(path.toString());
        }
        return String.join(File.pathSeparator, names);
    }

    private static void run(Path dir, List<String> command) throws Exception {
        int code = new ProcessBuilder(command).directory(dir.toFile()).inheritIO().start().waitFor();
        if (code != 0) {
            System.err.println("koop: failed with exit code " + code + ": " + String.join(" ", command));
            System.exit(code);
        }
    }
}
