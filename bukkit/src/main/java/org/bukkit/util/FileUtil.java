package org.bukkit.util;

import java.nio.channels.FileChannel;
import java.nio.ByteBuffer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/**
 * Class containing file utilities
 */
public class FileUtil {

    /**
     * Copies one file to another location without damaging an existing destination
     * if the copy or final replacement fails.
     *
     * @param inFile the source filename
     * @param outFile the target filename
     * @return true on success
     */
    public static boolean copy(File inFile, File outFile) {
        if (inFile == null || outFile == null || !inFile.isFile()) {
            return false;
        }

        FileChannel in = null;
        FileChannel out = null;
        Path stagedFile = null;
        try {
            Path source = inFile.getCanonicalFile().toPath();
            Path destination = resolveDestination(outFile.toPath());
            if (Files.exists(destination) && Files.isSameFile(source, destination)) {
                return true;
            }
            if (Files.exists(destination) && !destination.toFile().canWrite()) {
                return false;
            }
            Path parent = destination.getParent();
            if (parent == null) {
                return false;
            }

            Set<PosixFilePermission> permissions = null;
            if (Files.exists(destination)) {
                try {
                    permissions = Files.getPosixFilePermissions(destination);
                } catch (IOException ignored) {
                    // POSIX permissions are not available on every filesystem.
                } catch (UnsupportedOperationException ignored) {
                    // POSIX permissions are not available on every filesystem.
                }
            }

            stagedFile = Files.createTempFile(parent, "bukkit-copy-", ".tmp");
            in = new FileInputStream(source.toFile()).getChannel();
            out = new FileOutputStream(stagedFile.toFile()).getChannel();
            copyChannels(in, out);
            in.close();
            in = null;
            out.close();
            out = null;

            if (permissions != null) {
                try {
                    Files.setPosixFilePermissions(stagedFile, permissions);
                } catch (IOException ignored) {
                    // Keep the staged file's defaults if the filesystem cannot copy the old mode.
                } catch (UnsupportedOperationException ignored) {
                    // Keep the staged file's defaults if the filesystem cannot copy the old mode.
                }
            }
            replaceFileAtomically(stagedFile, destination);
            stagedFile = null;
            return true;
        } catch (IOException ioe) {
            return false;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                    // Best effort cleanup after a failed copy.
                }
            }
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ignored) {
                    // Best effort cleanup after a failed copy.
                }
            }
            if (stagedFile != null) {
                try {
                    Files.deleteIfExists(stagedFile);
                } catch (IOException ignored) {
                    // Best effort cleanup; the old destination remains untouched.
                }
            }
        }
    }

    private static void copyChannels(FileChannel in, FileChannel out) throws IOException {
        long position = 0;
        long size = in.size();
        ByteBuffer fallback = ByteBuffer.allocate(8192);

        while (position < size) {
            long transferred = in.transferTo(position, 10 * 1024 * 1024, out);
            if (transferred > 0) {
                position += transferred;
                continue;
            }

            // FileChannel.transferTo may legally make no progress on some platforms.
            // Fall back to a positional read/write and fail cleanly if that also stalls.
            fallback.clear();
            int read = in.read(fallback, position);
            if (read <= 0) {
                throw new IOException("File copy made no progress at byte " + position);
            }
            fallback.flip();
            while (fallback.hasRemaining()) {
                if (out.write(fallback) <= 0) {
                    throw new IOException("File copy made no progress writing byte " + position);
                }
            }
            position += read;
        }
    }

    private static Path resolveDestination(Path path) throws IOException {
        Path destination = path.toAbsolutePath().normalize();
        Set<Path> visited = new HashSet<Path>();
        while (Files.isSymbolicLink(destination)) {
            if (!visited.add(destination)) {
                throw new IOException("Symbolic link loop in copy destination: " + destination);
            }
            Path link = Files.readSymbolicLink(destination);
            destination = link.isAbsolute() ? link : destination.getParent().resolve(link);
            destination = destination.toAbsolutePath().normalize();
        }
        return destination;
    }

    static void replaceFileAtomically(Path stagedFile, Path destination) throws IOException {
        try {
            Files.move(stagedFile, destination, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(stagedFile, destination, StandardCopyOption.REPLACE_EXISTING);
        } catch (FileAlreadyExistsException unsupported) {
            Files.move(stagedFile, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
