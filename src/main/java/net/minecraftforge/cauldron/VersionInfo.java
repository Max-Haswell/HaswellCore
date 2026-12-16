package net.minecraftforge.cauldron;

import argo.jdom.JdomParser;
import argo.jdom.JsonNode;
import argo.jdom.JsonRootNode;
import com.google.common.base.Charsets;
import com.google.common.base.Splitter;
import com.google.common.base.Throwables;
import com.google.common.collect.Iterables;
import com.google.common.io.ByteStreams;

import java.io.*;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.HashSet;
import java.util.Set;

public class VersionInfo {
    public static final VersionInfo INSTANCE = new VersionInfo();
    public final JsonRootNode versionData;

    public VersionInfo() {
        InputStream installProfile = getClass().getResourceAsStream("/cauldron_libs.json");
        if (installProfile == null) {
            throw new IllegalStateException("Missing bundled version profile /cauldron_libs.json");
        }
        JdomParser parser = new JdomParser();

        try (InputStreamReader reader = new InputStreamReader(installProfile, Charsets.UTF_8)) {
            versionData = parser.parse(reader);
        } catch (Exception e) {
            throw Throwables.propagate(e);
        }
    }

    public static String getProfileName() {
        return INSTANCE.versionData.getStringValue("install", "profileName");
    }

    public static String getVersionTarget() {
        return INSTANCE.versionData.getStringValue("install", "target");
    }

    public static File getLibraryPath(File root) {
        String path = INSTANCE.versionData.getStringValue("install", "path");
        String[] split = Iterables.toArray(Splitter.on(':').omitEmptyStrings().split(path), String.class);
        File dest = root;
        Iterable<String> subSplit = Splitter.on('.').omitEmptyStrings().split(split[0]);
        for (String part : subSplit) {
            dest = new File(dest, part);
        }
        dest = new File(new File(dest, split[1]), split[2]);
        String fileName = split[1] + "-" + split[2] + ".jar";
        return new File(dest, fileName);
    }

    public static String getVersion() {
        return INSTANCE.versionData.getStringValue("install", "version");
    }

    public static String getWelcomeMessage() {
        return INSTANCE.versionData.getStringValue("install", "welcome");
    }

    public static String getLogoFileName() {
        return INSTANCE.versionData.getStringValue("install", "logo");
    }

    public static JsonNode getVersionInfo() {
        return INSTANCE.versionData.getNode("versionInfo");
    }

    public static File getMinecraftFile(File path) {
        return new File(new File(path, getMinecraftVersion()), getMinecraftVersion() + ".jar");
    }

    public static String getContainedFile() {
        return INSTANCE.versionData.getStringValue("install", "filePath");
    }

    public static void extractFile(File path) throws IOException {
        INSTANCE.doFileExtract(path);
    }

    public static String getMinecraftVersion() {
        return INSTANCE.versionData.getStringValue("install", "minecraft");
    }

    private void doFileExtract(File path) throws IOException {
        String resourcePath = "/" + getContainedFile();
        InputStream inputStream = getClass().getResourceAsStream(resourcePath);
        System.out.println("doFileExtract path = " + path.getAbsolutePath() + ", resource = " + resourcePath);
        ResourceExtractor.copy(inputStream, path, resourcePath);
    }

    /** Owns and closes both streams; kept separate so extraction can be tested without a resource file. */
    static final class ResourceExtractor {
        static void copy(InputStream inputStream, File path, String resourcePath) throws IOException {
            if (inputStream == null) {
                throw new FileNotFoundException("Bundled resource not found: " + resourcePath);
            }

            Path destination;
            Path parent;
            Path stagedFile = null;
            boolean moved = false;
            try (InputStream input = inputStream) {
                destination = resolveDestination(path.toPath());
                parent = destination.getParent();
                if (parent == null) {
                    throw new IOException("Resource destination has no parent directory: " + path);
                }
                Files.createDirectories(parent);

                Set<PosixFilePermission> permissions = null;
                if (Files.exists(destination)) {
                    try {
                        permissions = Files.getPosixFilePermissions(destination);
                    } catch (IOException unsupported) {
                        // POSIX permissions are not available on every filesystem.
                    } catch (UnsupportedOperationException unsupported) {
                        // POSIX permissions are not available on every filesystem.
                    }
                }

                stagedFile = Files.createTempFile(parent, "version-resource-", ".tmp");
                try (OutputStream output = Files.newOutputStream(stagedFile)) {
                    ByteStreams.copy(input, output);
                }
                if (permissions != null) {
                    try {
                        Files.setPosixFilePermissions(stagedFile, permissions);
                    } catch (IOException ignored) {
                        // Keep the staged file's defaults if the filesystem cannot copy the old mode.
                    } catch (UnsupportedOperationException ignored) {
                        // POSIX permissions are not available on every filesystem.
                    }
                }
                replaceResourceFile(stagedFile, destination);
                moved = true;
            } finally {
                if (stagedFile != null && !moved) {
                    Files.deleteIfExists(stagedFile);
                }
            }
        }

        private static Path resolveDestination(Path path) throws IOException {
            Path destination = path.toAbsolutePath().normalize();
            Set<Path> visited = new HashSet<Path>();
            while (Files.isSymbolicLink(destination)) {
                if (!visited.add(destination)) {
                    throw new IOException("Symbolic link loop in resource destination: " + destination);
                }
                Path link = Files.readSymbolicLink(destination);
                destination = link.isAbsolute() ? link : destination.getParent().resolve(link);
                destination = destination.toAbsolutePath().normalize();
            }
            return destination;
        }

        private static void replaceResourceFile(Path stagedFile, Path destination) throws IOException {
            try {
                Files.move(stagedFile, destination, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException | FileAlreadyExistsException unsupported) {
                Files.move(stagedFile, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
}
