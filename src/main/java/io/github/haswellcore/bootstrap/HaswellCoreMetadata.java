package io.github.haswellcore.bootstrap;

import cpw.mods.fml.common.FMLLog;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

public class HaswellCoreMetadata {

    public static final String HASWELL_VERSION;
    public static final int FORGE_BUILD_VERSION;
    public static final boolean IS_DEV_BUILD;
    /** Every shipped library, as {@code group:artifact:version} - what this server must have on disk. */
    public static final String[] NEEDED_LIBRARIES;
    /**
     * The shipped libraries the jar's {@code Class-Path} deliberately leaves out, as
     * {@code group:artifact:version:minimumJavaMajor}.
     *
     * @see DeferredLibraries
     */
    public static final String[] DEFERRED_LIBRARIES;
    public static final String NECRO_TEMPUS_REQUIRED = "This method requires HaswellCore NecroTempus to work, you can get it at https://github.com/CrucibleMC/NecroTempus.";

    static {
        String parsedVersion = "unknown";
        boolean parsedIsDevBuild = false;
        int forgeBuild = 0;
        String[] libraries = new String[0];
        String[] deferred = new String[0];
        try {
            Enumeration<URL> resources = HaswellCoreMetadata.class.getClassLoader()
                    .getResources("META-INF/MANIFEST.MF");
            while (resources.hasMoreElements()) {
                URL url = resources.nextElement();
                Manifest manifest = new Manifest();
                try (InputStream input = url.openStream()) {
                    manifest.read(input);
                } catch (IOException unreadableManifest) {
                    // An unrelated broken manifest must not prevent a later Forge manifest
                    // on the classpath from supplying the core metadata.
                    continue;
                }
                Attributes attributes = manifest.getMainAttributes();
                if (attributes.getValue("Forge-Version") == null)
                    continue;
                parsedVersion = Optional.ofNullable(attributes.getValue("Implementation-Version")).orElse(parsedVersion);
                parsedIsDevBuild = parsedVersion.contains("dev");
                forgeBuild = Integer.parseInt(System.getProperty("thermos.forgeRevision", "0"));
                libraries = splitList(attributes.getValue("HaswellCore-Libs"));
                deferred = splitList(attributes.getValue("HaswellCore-Deferred-Libs"));
                if (forgeBuild == 0) {
                    Properties fmlversion = new Properties();
                    try (InputStream input = HaswellCoreMetadata.class.getResourceAsStream("/fmlversion.properties")) {
                        if (input == null) {
                            throw new IOException("Missing bundled /fmlversion.properties");
                        }
                        fmlversion.load(input);
                    }
                    forgeBuild = Integer.parseInt(String.valueOf(fmlversion.getProperty(
                            "fmlbuild.build.number", "0")));
                }
                break;
            }
        } catch (Exception e) {
            FMLLog.severe("[HaswellCore] Unable to parse metadata.");
            e.printStackTrace();
        }
        if (forgeBuild == 0)
            throw new RuntimeException("Unable to parse forge version");
        HASWELL_VERSION = parsedVersion;
        IS_DEV_BUILD = parsedIsDevBuild;
        FORGE_BUILD_VERSION = forgeBuild;
        NEEDED_LIBRARIES = filterUnsupportedByJvm(libraries, deferred);
        DEFERRED_LIBRARIES = deferred;
    }

    /**
     * Drops deferred libraries this JVM is too old to load from the integrity-check list,
     * so a Java 8 server does not need to load a jar it can never use. The distribution archive
     * still contains the deferred libraries for a later JVM that supports them.
     */
    private static String[] filterUnsupportedByJvm(String[] libraries, String[] deferred) {
        int javaMajor = currentJavaMajorVersion();
        List<String> unsupported = new ArrayList<String>();
        for (String entry : deferred) {
            int versionSeparator = entry.lastIndexOf(':');
            if (versionSeparator < 0) {
                continue;
            }
            try {
                if (javaMajor < Integer.parseInt(entry.substring(versionSeparator + 1))) {
                    unsupported.add(entry.substring(0, versionSeparator));
                }
            } catch (NumberFormatException notAJavaVersion) {
                // DeferredLibraries.attachSupported reports malformed entries; nothing to filter here.
            }
        }
        if (unsupported.isEmpty()) {
            return libraries;
        }
        List<String> filtered = new ArrayList<String>();
        for (String library : libraries) {
            if (!unsupported.contains(library)) {
                filtered.add(library);
            }
        }
        return filtered.toArray(new String[0]);
    }

    /** The major version of the running JVM: 8 for 1.8.0_xxx, 11 for 11.0.x and so on. */
    private static int currentJavaMajorVersion() {
        return parseJavaMajorVersion(System.getProperty("java.version", "1.8"));
    }

    /** Package-private for the regression self-test; accepts early-access suffixes such as {@code 25-ea}. */
    static int parseJavaMajorVersion(String version) {
        if (version == null || version.isEmpty()) {
            return 1;
        }
        String[] parts = version.split("\\.");
        try {
            int first = parseLeadingNumber(parts[0]);
            if (first == 1) {
                return parts.length > 1 ? parseLeadingNumber(parts[1]) : 1;
            }
            return first;
        } catch (NumberFormatException notANumber) {
            return 1;
        }
    }

    private static int parseLeadingNumber(String value) {
        int end = 0;
        while (end < value.length() && Character.isDigit(value.charAt(end))) {
            end++;
        }
        if (end == 0) {
            throw new NumberFormatException("No numeric Java version prefix in " + value);
        }
        return Integer.parseInt(value.substring(0, end));
    }

    /** Reads a space separated manifest attribute; an absent or empty one yields no entries. */
    private static String[] splitList(String attribute) {
        if (attribute == null) {
            return new String[0];
        }
        String flattened = attribute.replace("\n", "").trim();
        return flattened.isEmpty() ? new String[0] : flattened.split(" ");
    }

    private HaswellCoreMetadata() {
    }
}
