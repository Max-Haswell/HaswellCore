package io.github.haswellcore.bootstrap;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class LibraryManager {

    /**
     * The {@code libraries} folder next to the server jar. The JVM resolves the jar's
     * {@code Class-Path} against the jar's own folder, not the working directory, so the
     * libraries archive must be extracted here.
     */
    public static final Path LIBRARY_ROOT = findLibraryRoot();

    private static Path findLibraryRoot() {
        CodeSource source = LibraryManager.class.getProtectionDomain().getCodeSource();
        if (source != null && source.getLocation() != null) {
            try {
                Path location = Paths.get(source.getLocation().toURI());
                if (Files.isRegularFile(location)) {
                    return location.getParent().resolve("libraries").toAbsolutePath();
                }
            } catch (URISyntaxException | RuntimeException notALocalFile) {
            }
        }
        return Paths.get("libraries").toAbsolutePath(); //not running from a jar, as in the dev workspace
    }

    /** Where {@code group:artifact:version} sits under a library root. */
    public static Path resolveJar(Path libraryRoot, String library) {
        return libraryRoot.resolve(relativeJarPath(library)).normalize().toAbsolutePath();
    }

    private static String relativeJarPath(String library) {
        String[] identifiers = library.split(":");
        if (identifiers.length != 3) {
            throw new IllegalArgumentException("Invalid identifier " + library);
        }
        return String.format("./%1$s/%2$s/%3$s/%2$s-%3$s.jar", identifiers[0].replace('.', '/'),
                identifiers[1], identifiers[2]);
    }

    /**
     * Checks every library required by this JVM against its adjacent MD5 sidecar.
     * Missing files and strict-mode checksum mismatches are returned as actionable
     * problems; this method never attempts a network request or changes a jar file.
     *
     * <p>In {@code warn} mode, a locally modified jar is intentionally kept and its
     * checksum sidecar is refreshed, for launchers such as GravitLauncher ServerWrapper
     * that patch libraries in place. Missing jars or sidecars still fail validation.</p>
     */
    public static List<String> findIntegrityProblems(Path libraryRoot, String[] neededLibraries)
            throws IOException, NoSuchAlgorithmException {
        List<String> problems = new ArrayList<String>();
        Boolean keepLocal = null;

        for (String neededLibrary : neededLibraries) {
            final String jarRelativeName = relativeJarPath(neededLibrary);
            final Path jarFile = libraryRoot.resolve(jarRelativeName).normalize().toAbsolutePath();
            final Path checksumFile = libraryRoot.resolve(jarRelativeName + ".md5").normalize().toAbsolutePath();
            final boolean jarExists = Files.isRegularFile(jarFile);
            final boolean checksumExists = Files.isRegularFile(checksumFile);

            if (!jarExists) {
                problems.add("missing JAR: " + neededLibrary + " (libraries/" + jarRelativeName.substring(2) + ")");
            }
            if (!checksumExists) {
                problems.add("missing checksum: " + neededLibrary + " (libraries/" + jarRelativeName.substring(2) + ".md5)");
            }
            if (!jarExists || !checksumExists) {
                continue;
            }

            final String checksum;
            try {
                checksum = String.join("", Files.readAllLines(checksumFile));
            } catch (IOException unreadableChecksum) {
                problems.add("unreadable checksum: " + neededLibrary + " (" + unreadableChecksum.getMessage() + ")");
                continue;
            }
            if (checksum.equals("skip")) {
                System.out.println("[HaswellCore] Skipping verification of " + neededLibrary);
                continue;
            }

            final String actualChecksum;
            try {
                actualChecksum = checksum(jarFile);
            } catch (IOException unreadableJar) {
                problems.add("unreadable JAR: " + neededLibrary + " (" + unreadableJar.getMessage() + ")");
                continue;
            }
            if (!checksum.equalsIgnoreCase(actualChecksum)) {
                if (keepLocal == null) {
                    keepLocal = keepModifiedLibraries();
                }
                if (keepLocal.booleanValue()) {
                    // ServerWrapper can intentionally rewrite a jar (for example, AuthLib).
                    // Keep that file and make the sidecar describe what is actually installed.
                    recordLocalChecksum(checksumFile, actualChecksum);
                    continue;
                }
                problems.add("checksum mismatch: " + neededLibrary + " (expected " + checksum
                        + ", actual " + actualChecksum + ")");
            }
        }
        return problems;
    }

    /**
     * Compatibility helper for callers that only need a pass/fail result.
     * No network access or library replacement is performed.
     */
    public static boolean checkIntegrity(Path libraryRoot, String[] neededLibraries)
            throws IOException, NoSuchAlgorithmException {
        return findIntegrityProblems(libraryRoot, neededLibraries).isEmpty();
    }

    /**
     * Rewrites the local {@code .md5} record so that it matches the file that actually
     * exists. Used in {@code warn} mode only, where a locally modified copy is kept on
     * purpose: launchers such as GravitLauncher's ServerWrapper patch libraries in place,
     * so the original checksum can never match again. The record then describes reality;
     * {@code strict} mode instead rejects the changed file without replacing it.
     */
    private static String checksum(Path file) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("MD5");
        try (InputStream input = Files.newInputStream(file)) {
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = input.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return encodeHex(digest.digest());
    }

    private static void recordLocalChecksum(Path checksumFile, String checksum) {
        try {
            Files.createDirectories(checksumFile.getParent());
            Files.write(checksumFile, checksum.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable recordFailed) {
            // best effort: a read-only directory just means the next start tries again
        }
    }

    /** Whether the previous start already announced the auto-detected warn policy. */
    private static final AtomicBoolean AUTO_WARN_ANNOUNCED = new AtomicBoolean(false);

    /**
     * Whether locally modified libraries are kept instead of being rejected.
     *
     * <p>Controlled by the {@code haswellcore.libraryIntegrity} system property (or
     * {@code inject.properties}): {@code strict} (the default) fails validation if a
     * checksum no longer matches; {@code warn} keeps the local file and refreshes its
     * checksum record. Missing jars and sidecars fail in both modes. A per-library
     * escape hatch also exists: a {@code .md5} file containing {@code skip}.</p>
     *
     * <p>When the property is not set and the JVM runs under GravitLauncher's ServerWrapper,
     * the policy defaults to {@code warn}: ServerWrapper's installAuthlib repacks the
     * vanilla server jar in place. The auto-detected choice is announced once in the log;
     * an explicit {@code strict} always wins.</p>
     */
    private static boolean keepModifiedLibraries() {
        String policy = System.getProperty("haswellcore.libraryIntegrity");
        if (policy == null || policy.trim().isEmpty()) {
            if (runningUnderGravitLauncher()) {
                if (AUTO_WARN_ANNOUNCED.compareAndSet(false, true)) {
                    System.out.println("[HaswellCore] GravitLauncher ServerWrapper detected; haswellcore.libraryIntegrity defaults to 'warn' (ServerWrapper patches libraries in place).");
                }
                policy = "warn";
            } else {
                policy = "strict";
            }
        }
        if (policy.equalsIgnoreCase("warn")) {
            return true;
        }
        if (!policy.equalsIgnoreCase("strict")) {
            System.out.println("[HaswellCore] Unknown haswellcore.libraryIntegrity value '" + policy + "', falling back to 'strict'.");
        }
        return false;
    }

    /**
     * Whether this JVM was started through GravitLauncher's ServerWrapper - its jar sits on
     * the system classpath, so the marker class resolves without initializing it.
     */
    private static boolean runningUnderGravitLauncher() {
        try {
            Class.forName("pro.gravit.launcher.server.ServerWrapper", false,
                ClassLoader.getSystemClassLoader());
            return true;
        } catch (Throwable notOnSystemClasspath) {
            try {
                Class.forName("pro.gravit.launcher.server.ServerWrapper", false,
                    LibraryManager.class.getClassLoader());
                return true;
            } catch (Throwable notUnderWrapper) {
                return false;
            }
        }
    }

    //==================================================================================================================
    // From https://stackoverflow.com/a/58118078
    //==================================================================================================================
    private static final char[] LOOKUP_TABLE_LOWER = new char[]{0x30, 0x31, 0x32, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38, 0x39, 0x61, 0x62, 0x63, 0x64, 0x65, 0x66};
    private static final char[] LOOKUP_TABLE_UPPER = new char[]{0x30, 0x31, 0x32, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38, 0x39, 0x41, 0x42, 0x43, 0x44, 0x45, 0x46};

    public static String encodeHex(byte[] byteArray, boolean upperCase, ByteOrder byteOrder) {

        // our output size will be exactly 2x byte-array length
        final char[] buffer = new char[byteArray.length * 2];

        // choose upper or lower case lookup table
        final char[] lookup = upperCase ? LOOKUP_TABLE_UPPER : LOOKUP_TABLE_LOWER;

        int index;
        for (int i = 0; i < byteArray.length; i++) {
            // for little endian we count from last to first
            index = (byteOrder == ByteOrder.BIG_ENDIAN) ? i : byteArray.length - i - 1;
            buffer[i << 1] = lookup[(byteArray[index] >> 4) & 0xF];
            buffer[(i << 1) + 1] = lookup[(byteArray[index] & 0xF)];
        }
        return new String(buffer);
    }

    public static String encodeHex(byte[] byteArray) {
        return encodeHex(byteArray, false, ByteOrder.BIG_ENDIAN);
    }
    //==================================================================================================================

}
