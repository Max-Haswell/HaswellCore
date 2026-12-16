package io.github.haswellcore.bootstrap;

import cpw.mods.fml.common.launcher.FMLTweaker;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarInputStream;
import java.util.jar.Manifest;
import java.util.stream.Collectors;

// DO NOT TRY TO LOAD ANY MINECRAFT CLASS FROM HERE, THIS CLASS IS LOADED BEFORE EVERYTHING ON THE SERVER ENTRYPOINT
// Also avoid using streams here
public class HaswellCoreServerMainHook {
    private static final Path LIBRARY_ROOT = LibraryManager.LIBRARY_ROOT;
    public static final PrintStream originalOut = System.out;
    public static final PrintStream originalErr = System.err;
    private static boolean injectPropertiesLoaded;

    /** Resolves the bootstrap config beside the server jar, retaining a pre-existing CWD config as fallback. */
    static File resolveInjectPropertiesFile(Path libraryRoot, Path workingDirectory) {
        Path working = workingDirectory.toAbsolutePath().normalize();
        Path serverDirectory = libraryRoot.toAbsolutePath().normalize().getParent();
        if (serverDirectory == null) {
            serverDirectory = working;
        }
        Path besideJar = serverDirectory.resolve("inject.properties");
        Path legacyWorkingDirectoryFile = working.resolve("inject.properties");
        if (!besideJar.equals(legacyWorkingDirectoryFile)
                && !Files.exists(besideJar)
                && Files.isRegularFile(legacyWorkingDirectoryFile)) {
            return legacyWorkingDirectoryFile.toFile();
        }
        return besideJar.toFile();
    }

    /** Applies file settings only where the JVM has no value; command-line -D options win. */
    static void applyBootstrapProperties(Properties propertiesToInject) {
        mirrorLegacyBootstrapProperties();
        for (Map.Entry<Object, Object> entry : propertiesToInject.entrySet()) {
            String name = (String) entry.getKey();
            if (System.getProperty(name) == null) {
                System.setProperty(name, (String) entry.getValue());
            }
        }
        // Map aliases from the file after applying it, while preserving command-line values
        // already mirrored above into their canonical haswellcore.* names.
        mirrorLegacyBootstrapProperties();
    }

    private static void mirrorLegacyBootstrapProperties() {
        for (String name : System.getProperties().stringPropertyNames()) {
            if (name.startsWith("crucible.")) {
                String modern = "haswellcore." + name.substring("crucible.".length());
                if (System.getProperty(modern) == null) {
                    System.setProperty(modern, System.getProperty(name));
                }
            }
        }
        for (String name : System.getProperties().stringPropertyNames()) {
            if (name.startsWith("haswell.")) {
                String modern = "haswellcore." + name.substring("haswell.".length());
                if (System.getProperty(modern) == null) {
                    System.setProperty(modern, System.getProperty(name));
                }
            }
        }
    }

    /** Loads the bootstrap config before any early console consumer freezes localization settings. */
    public static synchronized void loadInjectProperties() {
        if (injectPropertiesLoaded) {
            return;
        }
        File injectFile = resolveInjectPropertiesFile(LIBRARY_ROOT, Paths.get("."));
        try {
            if (!injectFile.exists()) {
                // Copy the bundled template verbatim: Properties.store() drops every comment,
                // and the template's comments are the whole point of the file.
                if (!io.github.haswellcore.util.HaswellCoreFiles.copyResource("inject.properties", injectFile)) {
                    Properties internalProperties = new Properties();
                    try (InputStream input = HaswellCoreServerMainHook.class.getClassLoader()
                            .getResourceAsStream("inject.properties")) {
                        if (input == null) {
                            throw new IOException("Missing bundled inject.properties template");
                        }
                        internalProperties.load(new InputStreamReader(input, StandardCharsets.UTF_8));
                    }
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    internalProperties.store(output,
                        "All properties in this file will be injected into System Properties before the server starts. Useful for shared hostings");
                    writeInjectPropertiesAtomically(injectFile, output.toByteArray());
                }
            }
            Properties propertiesToInject = new Properties();
            try (InputStreamReader reader = new InputStreamReader(
                    new FileInputStream(injectFile), StandardCharsets.UTF_8)) {
                propertiesToInject.load(reader);
            }
            applyBootstrapProperties(propertiesToInject);
            injectPropertiesLoaded = true;
        } catch (IOException e) {
            throw new RuntimeException("Could not load bootstrap properties from " + injectFile, e);
        }
    }

    static void writeInjectPropertiesAtomically(File file, byte[] contents) throws IOException {
        Path destination = resolveInjectPropertiesTarget(file.toPath());
        Path parent = destination.getParent();
        if (parent == null) {
            throw new IOException("Bootstrap properties file has no parent directory: " + file);
        }
        Files.createDirectories(parent);

        Path stagedFile = Files.createTempFile(parent, "inject-properties-", ".tmp");
        boolean moved = false;
        try {
            Files.write(stagedFile, contents);
            try {
                // Do not replace an existing file: another bootstrap thread may have won the race.
                Files.move(stagedFile, destination);
                moved = true;
            } catch (FileAlreadyExistsException anotherWriterWon) {
                // The winning file is already a complete copy; preserve it.
            }
        } finally {
            if (!moved) {
                Files.deleteIfExists(stagedFile);
            }
        }
    }

    private static Path resolveInjectPropertiesTarget(Path path) throws IOException {
        Path destination = path.toAbsolutePath().normalize();
        Set<Path> visited = new HashSet<Path>();
        while (Files.isSymbolicLink(destination)) {
            if (!visited.add(destination)) {
                throw new IOException("Symbolic link loop in bootstrap properties path: " + destination);
            }
            Path link = Files.readSymbolicLink(destination);
            destination = link.isAbsolute() ? link : destination.getParent().resolve(link);
            destination = destination.toAbsolutePath().normalize();
        }
        return destination;
    }

    public static void relaunchMain(String[] args) throws Exception {
        loadInjectProperties();

        if(System.getProperty("java.class.loader") == null) {
            System.setProperty("rfb.skipClassLoaderCheck", "true");
        }
        System.setProperty("java.util.logging.manager", "io.github.haswellcore.JulLogManager");
        // The property is read once, when java.util.logging.LogManager is first touched.
        // Wrappers such as GravitLauncher's ServerWrapper initialize JUL before this hook runs,
        // so the property arrives too late and every Logger.getLogger(...) keeps handing out
        // default-tree loggers that publish through the root ConsoleHandler - SimpleFormatter's
        // two-line, locale-dependent records on stderr ("дек 03, 2026 8:30:43 PM
        // org.bukkit.Bukkit setServer" + "INFO: ..."), interleaving badly with the
        // [HH:mm:ss] [LEVEL] console. Reroute the existing default tree to log4j2 when the
        // property-based bridge did not win the race.
        ensureJulBridgeFallback();
        // Console localization (haswellcore.language / assets/haswellcore/lang) must be in
        // place before log4j2 captures System.out for its console appenders - and before
        // the first bootstrap line is printed, so even "Running pre-launch tweaks" is
        // translated when the language comes from -D or from inject.properties above.
        HaswellCoreConsoleStream.install();
        // The very first HaswellCore line of every log: which core build is running. Without
        // it a pasted console log carries no version at the top, and telling apart "the error
        // from v49" from "the error from v50" means digging through the whole transcript.
        System.out.println("[HaswellCore] HaswellCore version: " + readCoreVersion());
        try {
            // Configure log4j2 right now, while System.out is still this wrapper. The
            // console appenders either capture this stream at configuration time
            // (follow=false) or resolve the current System.out / the base stream of
            // FML's TracingPrintStream at write time (follow=true) - and that base
            // stream is this wrapper too. Leaving configuration to FML let some setups
            // end up with appenders holding a stream from outside the wrapper, so every
            // log4j2 line shipped untranslated (v20 Windows bug: decorated English
            // console lines such as "[Class:method:line]: Unknown command...").
            org.apache.logging.log4j.LogManager.getLogger("HaswellCore");
        } catch (Throwable ignored) {
            // No log4j2 loadable at this point - nothing to configure yet, FML will.
        }
        if ("ru".equals(io.github.haswellcore.util.HaswellCoreLang.language())) {
            // One-line diagnostic in the admin's own log: proves the wrapper is
            // installed, the catalog is loaded and the head split tolerates ANSI and
            // strips FML decorations. If console translation ever regresses again,
            // this line says at which stage.
            String probeRu = "Подготовка уровня \"world\"";
            String clean = io.github.haswellcore.util.HaswellCoreLang.translateConsoleLine(
                "[00:00:00] [INFO] Preparing level \"world\"");
            String ansi = io.github.haswellcore.util.HaswellCoreLang.translateConsoleLine(
                "[00:00:00] [\033[39m\033[1;32mINFO\033[39m] Preparing level \"world\"");
            String deco = io.github.haswellcore.util.HaswellCoreLang.translateConsoleLine(
                "[00:00:00] [INFO] [a.b.C:m:1]: Preparing level \"world\"");
            System.out.println("[HaswellCore] Console self-check (ru): plain="
                + (clean.equals("[00:00:00] [INFO] " + probeRu) ? "ok" : "FAILED:" + clean)
                + " ansi=" + (ansi.endsWith("] " + probeRu) ? "ok" : "FAILED:" + ansi)
                + " decoration=" + (deco.equals("[00:00:00] [INFO] " + probeRu) ? "stripped" : "KEPT:" + deco)
                + " stdout=" + System.out.getClass().getSimpleName());
            // Appender inventory: which class and which jar provides each log4j2
            // appender right after configuration. If a console line still arrives
            // untranslated, this line says whether the vendored ConsoleAppender
            // (server jar) or the log4j-core copy (RFB jar) is the active one.
            try {
                StringBuilder appenders = new StringBuilder();
                for (org.apache.logging.log4j.core.Appender appender
                        : ((org.apache.logging.log4j.core.LoggerContext) org.apache.logging.log4j.LogManager.getContext(false))
                                .getConfiguration().getAppenders().values()) {
                    if (appenders.length() > 0) {
                        appenders.append(", ");
                    }
                    appenders.append(appender.getName()).append('=').append(appender.getClass().getName());
                    try {
                        appenders.append('@').append(appender.getClass().getProtectionDomain().getCodeSource().getLocation());
                    } catch (Throwable noCodeSource) {
                        appenders.append("@<unknown-source>");
                    }
                }
                // File-only on purpose: the console keeps just the one-line self-check,
                // the full inventory goes to logs/latest.log under the "haswellcore-diag"
                // marker (MarkerFilter in log4j2.xml keeps it off the console appenders).
                org.apache.logging.log4j.LogManager.getLogger("HaswellCore")
                    .log(org.apache.logging.log4j.Level.INFO,
                         org.apache.logging.log4j.MarkerManager.getMarker("haswellcore-diag"),
                         "[HaswellCore] Console self-check (ru): appenders: " + appenders);
            } catch (Throwable t) {
                try {
                    org.apache.logging.log4j.LogManager.getLogger("HaswellCore")
                        .log(org.apache.logging.log4j.Level.WARN,
                             org.apache.logging.log4j.MarkerManager.getMarker("haswellcore-diag"),
                             "[HaswellCore] Console self-check (ru): appenders unavailable: " + t);
                } catch (Throwable t2) {
                    System.err.println("[HaswellCore] Console self-check (ru): appenders unavailable: " + t);
                }
            }
        }
        System.out.println("[HaswellCore] Running pre-launch tweaks");
        installDefaultServerIcon();
        if(!Boolean.getBoolean("haswellcore.skipFixClasspath")) {
            fixClasspathProperty();
        }

        List<String> libraryProblems = verifyLibraries();
        if (!libraryProblems.isEmpty()) {
            reportLibraryProblems(libraryProblems);
            throw new IllegalStateException("Required server libraries are missing or invalid; see the HaswellCore messages above");
        }

        System.out.println("[HaswellCore] Everything in check, booting the server");
        logBootstrapDiagnostics();
    }

    /**
     * JUL-to-log4j2 bridge fallback. The logic lives in {@link io.github.haswellcore.JulLogManager#ensureBridgeInstalled()}
     * so the SLF4J binding can install the very same bridge at binding-init time - ServerWrapper
     * logs through slf4j before this hook runs, and those first records must not reach JUL's
     * default two-line ConsoleHandler either. See that method for the full rationale.
     */
    private static void ensureJulBridgeFallback() {
        io.github.haswellcore.JulLogManager.ensureBridgeInstalled();
    }

    /**
     * Prints where the security-sensitive bootstrap classes come from. Wrappers such as
     * GravitLauncher's ServerWrapper put their own jars - and an unrelocated gson/authlib - ahead of
     * the server's on the classpath, so knowing which jar actually provides authlib, gson and RFB
     * turns session/auth bugs from guesswork into a one-line answer in the server log.
     */
    private static void logBootstrapDiagnostics() {
        String authlib = "not found";
        String gson = "not found";
        String rfb = "not found";
        for (String entry : bootstrapClasspath()) {
            File file = new File(entry);
            if (!file.isFile() || !entry.toLowerCase(Locale.ROOT).endsWith(".jar")) {
                continue;
            }
            try (JarInputStream jar = new JarInputStream(new FileInputStream(file))) {
                JarEntry jarEntry;
                while ((jarEntry = jar.getNextJarEntry()) != null) {
                    String name = jarEntry.getName();
                    if (authlib.equals("not found") && name.startsWith("com/mojang/authlib/")) {
                        // Any entry of the authlib package counts: wrapper jars ship partial
                        // bundles (GameProfile without Yggdrasil), and for the auth debugging
                        // this line exists for it matters which jar wins the classpath race,
                        // not which authlib classes it carries.
                        authlib = file.getName();
                    } else if (name.equals("com/google/gson/Gson.class") && gson.equals("not found")) {
                        gson = file.getName();
                    } else if (name.equals("com/gtnewhorizons/retrofuturabootstrap/MainStartOnFirstThread.class") && rfb.equals("not found")) {
                        rfb = file.getName();
                    }
                }
            } catch (IOException unreadableJar) {
                //not a readable jar, skip it
            }
            if (!authlib.equals("not found") && !gson.equals("not found") && !rfb.equals("not found")) {
                break;
            }
        }
        System.out.println("[HaswellCore] Boot diagnostics: Java " + System.getProperty("java.version", "?")
            + " (" + System.getProperty("os.arch", "?") + "), "
            + describeProvider("authlib", authlib) + ", "
            + describeProvider("gson", gson) + ", "
            + describeProvider("RFB", rfb));
    }

    /** "authlib from X.jar" when a jar provides the class, "authlib not found" when none does. */
    private static String describeProvider(String what, String jar) {
        return jar.equals("not found") ? what + " not found" : what + " from " + jar;
    }

    private static List<String> bootstrapClasspath() {
        List<String> entries = new ArrayList<>(Arrays.asList(System.getProperty("java.class.path", "").split(File.pathSeparator)));
        try {
            URL location = HaswellCoreServerMainHook.class.getProtectionDomain().getCodeSource().getLocation();
            if (location != null && location.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                entries.add(0, Paths.get(location.toURI()).toString());
            }
        } catch (RuntimeException | URISyntaxException noSource) {
            //running from a directory, as in the dev workspace; java.class.path still has the entries
        }
        return entries;
    }


    public static void serverMain(String[] args) {
        if (Boolean.parseBoolean(System.getProperty("haswellcore.i.know.what.i.am.doing.please.crash.the.server")))
            throw new RuntimeException("haswellcore.i.know.what.i.am.doing.please.crash.the.server=true! If you say so, crashing the server as you asked!");
    }

    /**
     * Drops the jar's built-in 64x64 server icon into the server directory when the
     * admin has none, so a fresh install already has a favicon in the server list -
     * and CraftServer's loadIcon (which runs much later, from the server directory)
     * picks it up on the very first boot instead of the second. A user-provided
     * server-icon.png is never overwritten; it always wins over the built-in default.
     */
    private static void installDefaultServerIcon() {
        try {
            io.github.haswellcore.util.HaswellCoreFiles.saveDefaultServerIcon(
                    LibraryManager.resolveServerIconFile());
        } catch (RuntimeException iconFailure) {
            // a missing favicon is never worth failing the boot over
        }
    }

    /**
     * The jar's {@code Implementation-Version} (e.g. {@code 1.7.10-haswellcore-v50}), read the
     * same way CraftServer picks it up later - from the manifest of the jar this class lives
     * in - with a resource-scan fallback for exploded/dev layouts (the scan only accepts a
     * manifest carrying {@code HaswellCore-Libs}, so ServerWrapper's manifest on the classpath
     * can never be mistaken for ours). Never throws: {@code unknown} is fine, a missing
     * version string is not worth failing the boot over.
     */
    private static String readCoreVersion() {
        try {
            Package pkg = HaswellCoreServerMainHook.class.getPackage();
            String version = pkg != null ? pkg.getImplementationVersion() : null;
            if (version != null && !version.trim().isEmpty()) {
                return version.trim();
            }
            Enumeration<URL> manifests = HaswellCoreServerMainHook.class.getClassLoader()
                .getResources("META-INF/MANIFEST.MF");
            while (manifests.hasMoreElements()) {
                Manifest manifest = new Manifest();
                try (InputStream input = manifests.nextElement().openStream()) {
                    manifest.read(input);
                }
                Attributes attrs = manifest.getMainAttributes();
                if (attrs.getValue("HaswellCore-Libs") != null) {
                    String found = attrs.getValue("Implementation-Version");
                    if (found != null && !found.trim().isEmpty()) {
                        return found.trim();
                    }
                }
            }
        } catch (Throwable ignored) {
            // cosmetic only
        }
        return "unknown";
    }

    private static List<String> verifyLibraries() throws IOException, NoSuchAlgorithmException {
        if (Boolean.parseBoolean(System.getProperty("haswellcore.skipLibraryVerification"))) {
            System.out.println("[HaswellCore] Skipping library integrity verification");
            return Collections.emptyList();
        }
        if (Files.exists(LIBRARY_ROOT) && !Files.isDirectory(LIBRARY_ROOT)) {
            throw new IllegalStateException(String.format("Library root '%s' is a file, aborting startup!", LIBRARY_ROOT.toAbsolutePath()));
        }
        return LibraryManager.findIntegrityProblems(LIBRARY_ROOT, HaswellCoreMetadata.NEEDED_LIBRARIES);
    }

    private static void reportLibraryProblems(List<String> problems) {
        System.out.println("[HaswellCore] Server libraries are missing or failed checksum verification. Automatic downloads are disabled.");
        final int maxProblemsToPrint = 20;
        for (int i = 0; i < Math.min(problems.size(), maxProblemsToPrint); i++) {
            System.out.println("[HaswellCore] Library issue: " + problems.get(i));
        }
        if (problems.size() > maxProblemsToPrint) {
            System.out.println("[HaswellCore] Additional library issues not shown: " + (problems.size() - maxProblemsToPrint));
        }
        System.out.println("[HaswellCore] Download the matching HaswellCore-libraries.zip and extract it beside the server jar; it must create a libraries folder there.");
    }

    private static void fixClasspathProperty() {
        String classpathProperty = System.getProperty("java.class.path");
        if (classpathProperty == null) {
            return;
        }
        String[] classpath = classpathProperty.split(File.pathSeparator);
        URL location = HaswellCoreServerMainHook.class.getProtectionDomain().getCodeSource().getLocation();
        if(location == null || !location.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
            return;
        }
        try(JarInputStream input = new JarInputStream(location.openStream())){
            Manifest manifest = input.getManifest();
            String classPathFromManifest = (String) manifest.getMainAttributes().get(new Attributes.Name("Class-Path"));
            if (classPathFromManifest == null) {
                return;
            }
            String[] internalClasspath = classPathFromManifest.split(" ");
            //the JVM resolved these against the jar's folder; anyone reading the property resolves them against the working directory
            Path jarFolder = Paths.get(location.toURI()).getParent();
            Set<String> set = new HashSet<>();
            Collections.addAll(set, classpath);
            List<String> allClasspath = new ArrayList<>(classpath.length + internalClasspath.length);
            Collections.addAll(allClasspath, classpath);
            for(String s : internalClasspath) {
                String entry = jarFolder.resolve(s).toString();
                if(!set.contains(entry)) {
                    allClasspath.add(entry);
                }
            }
            System.setProperty("java.class.path", String.join(File.pathSeparator, allClasspath));
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    /**
     * Fallback classloader for bootstrap classes that must be visible before FML starts.
     *
     * <p>A plain {@code java -jar} launch resolves the manifest {@code Class-Path} through the system
     * classloader, so {@link #resolveBootstrapClass(ClassLoader, String)} finds RFB and ASM right away.
     * A wrapper that loads this jar into its own classloader breaks that: GravitLauncher's ServerWrapper
     * starts the server through a {@code PublicURLClassLoader} built only from its configured classpath
     * (its LAUNCHER classloader mode), which does not resolve the manifest {@code Class-Path} at all.
     * The fallback loader is assembled from this jar's own location plus the already corrected
     * {@code java.class.path} property, so every library HaswellCore ships is visible through it.</p>
     */
    private static volatile URLClassLoader wrapperClassLoader;

    /**
     * Resolves a bootstrap class, first through {@code currentLoader} and - if the wrapper that loaded
     * this jar hid the libraries from it - through a loader built from this jar's location and the
     * corrected {@code java.class.path}.
     */
    /**
     * Resolves the FML bootstrap entry point the launch wrapper hands over to.
     *
     * <p>The legacy {@code net.minecraft.launchwrapper.Launch} entry point - what vanilla 1.7.10
     * Forge uses - is the fallback path for Java 8 servers. RetroFutura Bootstrap's
     * {@code MainStartOnFirstThread} is enabled by default; set {@code haswellcore.rfb.enabled=false}
     * to opt out when using a vanilla launchwrapper. RFB is required on Java 9+, where the legacy
     * fallback prints a warning, and a missing or unreadable RFB also falls back to Launch.</p>
     */
    public static Class<?> resolveBootstrapEntry(ClassLoader currentLoader) throws ClassNotFoundException {
        if (Boolean.parseBoolean(System.getProperty("haswellcore.rfb.enabled", "true"))) {
            try {
                Class<?> rfb = resolveBootstrapClass(currentLoader, "com.gtnewhorizons.retrofuturabootstrap.MainStartOnFirstThread");
                System.out.println("[HaswellCore] FML bootstrap entry: RetroFuturaBootstrap");
                return rfb;
            } catch (ClassNotFoundException noRfb) {
                System.out.println("[HaswellCore] RetroFuturaBootstrap is not visible; falling back to the legacy launchwrapper entry point");
            }
        } else {
            // The bundled launchwrapper is an RFB-patched build whose Launch.main refuses to run
            // without RFB, so opting out only makes sense when RFB is not shipped at all.
            try {
                resolveBootstrapClass(currentLoader, "com.gtnewhorizons.retrofuturabootstrap.MainStartOnFirstThread");
                throw new IllegalStateException("haswellcore.rfb.enabled=false, but the bundled launchwrapper is a RetroFuturaBootstrap-patched build: its Launch.main refuses to run without RFB. Remove the flag, or ship a vanilla launchwrapper library instead.");
            } catch (ClassNotFoundException noRfb) {
                System.out.println("[HaswellCore] haswellcore.rfb.enabled=false and RetroFuturaBootstrap is not visible; using the legacy launchwrapper entry point");
            }
        }
        warnOnModernJava();
        return resolveBootstrapClass(currentLoader, "net.minecraft.launchwrapper.Launch");
    }

    /**
     * The legacy launchwrapper path is the vanilla 1.7.10 one and only works on Java 8; newer JVMs
     * need RetroFuturaBootstrap, so say so loudly instead of failing obscurely later.
     */
    private static void warnOnModernJava() {
        String[] parts = System.getProperty("java.version", "0").split("\\.");
        int major;
        try {
            major = parts[0].equals("1") && parts.length > 1 ? Integer.parseInt(parts[1]) : Integer.parseInt(parts[0]);
        } catch (NumberFormatException notNumeric) {
            return;
        }
        if (major >= 9) {
            System.out.println("[HaswellCore] WARNING: running on Java " + major + " with the legacy launchwrapper entry point; FML 1.7.10 needs RetroFuturaBootstrap there - set haswellcore.rfb.enabled=true");
        }
    }

    public static Class<?> resolveBootstrapClass(ClassLoader currentLoader, String name) throws ClassNotFoundException {
        try {
            return Class.forName(name, true, currentLoader);
        } catch (ClassNotFoundException notVisible) {
            try {
                return Class.forName(name, true, buildWrapperClassLoader());
            } catch (ClassNotFoundException stillNotVisible) {
                stillNotVisible.addSuppressed(notVisible);
                throw stillNotVisible;
            }
        }
    }

    private static synchronized URLClassLoader buildWrapperClassLoader() {
        if (wrapperClassLoader != null) {
            return wrapperClassLoader;
        }
        System.out.println("[HaswellCore] Bootstrap classes are not visible from the current classloader; building a fallback one from the server jar and java.class.path");
        Set<URL> urls = new LinkedHashSet<>();
        try {
            URL location = HaswellCoreServerMainHook.class.getProtectionDomain().getCodeSource().getLocation();
            if (location != null && location.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                urls.add(location);
            }
        } catch (RuntimeException noCodeSource) {
            //running from a directory, as in the dev workspace; java.class.path still has the entries
        }
        String classpathProperty = System.getProperty("java.class.path", "");
        for (String entry : classpathProperty.split(File.pathSeparator)) {
            if (entry.isEmpty()) {
                continue;
            }
            try {
                urls.add(Paths.get(entry).toUri().toURL());
            } catch (MalformedURLException badEntry) {
                //not usable as a URL, skip it
            }
        }
        wrapperClassLoader = new URLClassLoader(urls.toArray(new URL[0]), ClassLoader.getSystemClassLoader());
        return wrapperClassLoader;
    }

    public static void restoreStreams() {
        System.setOut(originalOut);
        System.setErr(originalErr);
    }
}