import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLConnection;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class Bootstrap {
    private static final String MAVEN = "https://repo1.maven.org/maven2/";
    private static final String KOTLIN = "2.5.0";
    private static final String KOTLIN_GROUP = "org/jetbrains/kotlin/";
    private static final String MAIN_CLASS = "com.varlanv.koop.MainKt";
    private static final String COMPILER_CLASS = "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler";
    private static final List<String> CLIENT_FLAGS = List.of("-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC");
    private static final String JDK = "jdk-27+35";
    private static final String JDK_URL =
        "https://github.com/adoptium/temurin27-binaries/releases/download/jdk-27%2B35/OpenJDK27U-jdk_";
    private static final String JDK_TAIL = "_hotspot_27_35";
    private static final Map<String, String> JDK_SHA256 = Map.of(
        "x64_linux", "1cf69a4848ffb728b3b260dfd45206a51566ab571a02a30092271d4c580bccbc",
        "aarch64_linux", "e4ec5c7276290c7bde0baecba9a29be4962f5388684296406a9799d465936087",
        "aarch64_mac", "a59626c926f0146a286cb535fc9a46499d6c46b3d79ae72168bbf18438fe49dd",
        "x64_windows", "2031c9c5c624737ed29a0624caaf5bcc25e74235834c28b4bfa88f7ba7a40e4a");
    private static final String LOCAL_VERSION = "local";
    private static final int TIMEOUT_MILLIS = 60_000;

    public static void main(String[] args) throws Exception {
        if (args.length != 0 && args.length != 4) {
            System.err.println("usage: java Bootstrap.java [<version> <url> <sources sha256> <koop home>]");
            System.exit(2);
        }
        try {
            if (args.length == 0) {
                local();
            } else {
                release(args[0], args[1], args[2], Path.of(args[3]).toAbsolutePath());
            }
        } catch (IOException | UnsupportedOperationException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
    }

    private static void local() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        if (!Files.isRegularFile(root.resolve("koop.json")) || !Files.isRegularFile(root.resolve("Bootstrap.java"))) {
            System.err.println("bootstrap: run it from the koop root: java Bootstrap.java");
            System.exit(2);
        }
        Path out = root.resolve("build").resolve("bootstrap");
        List<Path> jars = kotlinJars(out.resolve("toolchain"), root.resolve("jars"));
        Path java = javaBinary(Path.of(System.getProperty("java.home")));
        Path dir = out.resolve("koop");
        install(root, dir, jars, java, List.of("-Dkoop.version=" + LOCAL_VERSION));
        System.out.println("bootstrap: " + dir.resolve("bin"));
    }

    private static void release(String version, String url, String sourcesSha256, Path home) throws Exception {
        Path dir = home.resolve("versions").resolve(version);
        Files.createDirectories(dir.getParent());
        try (FileChannel channel = FileChannel.open(home.resolve("install.lock"),
            StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            FileLock lock = channel.tryLock();
            if (lock == null) {
                System.err.println("koop: another install is running, waiting");
                lock = channel.lock();
            }
            Path ready = dir.resolve("ready");
            if (Files.isRegularFile(ready)) {
                return;
            }
            System.err.println("koop: installing koop " + version);
            deleteTree(dir);
            Path work = dir.resolve("work");
            Files.createDirectories(work);
            Path zip = work.resolve("koop.zip");
            download(url + "/" + version + "/koop.zip", zip);
            verify(zip, sourcesSha256);
            Path sources = work.resolve("src");
            unzip(zip, sources);
            Path java = jdk(home, work);
            Path lib = dir.resolve("lib");
            install(sources, dir, kotlinJars(lib, lib), java,
                List.of("-Dkoop.version=" + version, "-Dkoop.url=" + url, "-Dkoop.home=" + home));
            Path scripts = dir.resolve("scripts");
            Files.createDirectories(scripts);
            Files.copy(sources.resolve("koop.sh"), scripts.resolve("koop.sh"));
            Files.copy(sources.resolve("koop.bat"), scripts.resolve("koop.bat"));
            deleteTree(work);
            Files.createFile(ready);
        }
    }

    private static Path jdk(Path home, Path work) throws Exception {
        String os = os();
        String platform = arch() + "_" + os;
        Path dir = home.resolve("jdks").resolve(JDK);
        Path javaHome = os.equals("mac") ? dir.resolve("Contents").resolve("Home") : dir;
        Path java = javaBinary(javaHome);
        if (Files.isRegularFile(java)) {
            return java;
        }
        String sha256 = JDK_SHA256.get(platform);
        if (sha256 == null) {
            throw new IOException("koop: no JDK for " + platform);
        }
        System.err.println("koop: downloading " + JDK);
        Path archive = work.resolve(os.equals("windows") ? "jdk.zip" : "jdk.tar.gz");
        download(JDK_URL + platform + JDK_TAIL + (os.equals("windows") ? ".zip" : ".tar.gz"), archive);
        verify(archive, sha256);
        Path unpacked = work.resolve("jdk");
        Files.createDirectories(unpacked);
        run(work, List.of("tar", "-xf", archive.toString(), "-C", unpacked.toString(), "--strip-components=1"));
        deleteTree(dir);
        Files.createDirectories(dir.getParent());
        Files.move(unpacked, dir, StandardCopyOption.ATOMIC_MOVE);
        return java;
    }

    private static List<Path> kotlinJars(Path stdlibDir, Path dir) throws Exception {
        Files.createDirectories(stdlibDir);
        Files.createDirectories(dir);
        List<Path> jars = new ArrayList<>();
        jars.add(fetch(stdlibDir, kotlin("kotlin-stdlib"),
            "6163cdd7e635d01bf9f0329f9b4e7f67bb46454497c235e82d129fee470183a7"));
        jars.add(fetch(dir, kotlin("kotlin-compiler-embeddable"),
            "16f389272d6bfd2a02dde9b2f5b99048de8a55ffa03877accb45ec46fba15b81"));
        jars.add(fetch(dir, kotlin("kotlin-script-runtime"),
            "a990932c6a7e24c06da8138f1641366f3ccf6b767c79a703c893e4d198789e21"));
        jars.add(fetch(dir, kotlin("kotlin-daemon-embeddable"),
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

    private static void install(Path sources, Path dir, List<Path> jars, Path java, List<String> properties)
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
        run(sources, List.of(java.toString(), "--enable-native-access=ALL-UNNAMED", "-cp", toolClasspath,
            COMPILER_CLASS, "-no-stdlib", "-no-reflect",
            "-nowarn", "-jvm-target", "27", "-cp", toolClasspath, "-d", koopJar.toString(),
            sources.resolve("src").toString()));

        List<String> flags = new ArrayList<>(CLIENT_FLAGS);
        flags.addAll(properties);
        String koopClasspath = join(installed);
        Path aotCache = dir.resolve("koop.aot");
        Files.deleteIfExists(aotCache);
        List<String> train = new ArrayList<>();
        train.add(java.toString());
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

        StringBuilder command = new StringBuilder("\"" + java + "\"");
        for (String flag : flags) {
            command.append(" \"").append(flag).append("\"");
        }
        command.append(" -cp \"").append(koopClasspath).append("\" ").append(MAIN_CLASS);

        Path unixLauncher = bin.resolve("koop");
        Files.writeString(unixLauncher, "#!/bin/sh\nexec " + command + " \"$@\"\n");
        if (!os().equals("windows")) {
            Files.setPosixFilePermissions(unixLauncher, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        Files.writeString(bin.resolve("koop.bat"),
            "@echo off\r\n" + command.toString().replace("%", "%%") + " %*\r\nexit /b %ERRORLEVEL%\r\n");
    }

    private static String os() {
        String name = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        if (name.startsWith("linux")) {
            return "linux";
        }
        if (name.startsWith("mac") || name.startsWith("darwin")) {
            return "mac";
        }
        if (name.startsWith("windows")) {
            return "windows";
        }
        throw new UnsupportedOperationException("koop: OS `" + System.getProperty("os.name") + "` is not supported");
    }

    private static String arch() {
        String name = System.getProperty("os.arch").toLowerCase(Locale.ROOT);
        if (name.equals("amd64") || name.equals("x86_64")) {
            return "x64";
        }
        if (name.equals("aarch64") || name.equals("arm64")) {
            return "aarch64";
        }
        throw new UnsupportedOperationException("koop: CPU `" + System.getProperty("os.arch") + "` is not supported");
    }

    private static Path javaBinary(Path javaHome) {
        return javaHome.resolve("bin").resolve(os().equals("windows") ? "java.exe" : "java");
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
                Path target = dir.resolve(entry.getName()).normalize();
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
