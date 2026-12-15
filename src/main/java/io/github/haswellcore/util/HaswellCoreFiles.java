package io.github.haswellcore.util;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;

/**
 * Small file helpers shared by the bootstrap and the server config writers.
 *
 * <p>The bundled configuration YAMLs carry their documentation as comments, and
 * {@code YamlConfiguration.save} / {@code Properties.store} would throw every comment
 * away. These helpers write the bundled file verbatim instead, so the explanations the
 * admin reads on disk are the ones the project ships - in Russian when
 * {@code haswellcore.language=ru} was explicitly requested, in English otherwise.</p>
 */
public final class HaswellCoreFiles {

    /**
     * Copies a classpath resource byte for byte to {@code target}. Returns true when
     * something was written; never throws - a missing resource or an unwritable target
     * leaves the caller's own default handling in charge.
     */
    public static boolean copyResource(String resourcePath, File target) {
        if (resourcePath == null || resourcePath.isEmpty() || target == null || target.isFile()) {
            return false;
        }
        if (target.exists()) {
            System.err.println("[HaswellCore] Could not write " + target + ": target is not a regular file");
            return false;
        }
        File parent = target.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
            System.err.println("[HaswellCore] Could not create directory " + parent);
            return false;
        }

        InputStream in = HaswellCoreFiles.class.getClassLoader().getResourceAsStream(resourcePath);
        if (in == null) {
            return false;
        }
        File temporaryFile = null;
        OutputStream out = null;
        try {
            // Stage the copy beside the destination, so crashes and read/write failures
            // cannot leave a truncated config that blocks a later bootstrap attempt.
            temporaryFile = File.createTempFile("hccore-", ".tmp", parent);
            out = new FileOutputStream(temporaryFile);
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
            out.close();
            out = null;
            // No REPLACE_EXISTING: if another caller won the race, keep its file intact.
            Files.move(temporaryFile.toPath(), target.toPath());
            temporaryFile = null;
            return true;
        } catch (IOException e) {
            System.err.println("[HaswellCore] Could not write " + target + ": " + e.getMessage());
            return false;
        } finally {
            closeQuietly(in);
            closeQuietly(out);
            if (temporaryFile != null) {
                temporaryFile.delete();
            }
        }
    }

    /**
     * Writes the jar's built-in 64x64 default server icon to {@code target} when the
     * admin has not provided their own. An existing {@code target} file is never
     * touched - a user-provided server-icon.png always wins over the built-in default.
     * Announces the install on the console (translated like every other line) and
     * stays silent when the resource is missing, so a stripped jar degrades to the
     * old "no icon" behaviour instead of failing the boot.
     */
    public static boolean saveDefaultServerIcon(File target) {
        if (target == null || target.isFile()) {
            return false;
        }
        if (copyResource("assets/haswellcore/server-icon.png", target)) {
            System.out.println("[HaswellCore] Installed the built-in default server icon as "
                + target.getName() + "; drop your own 64x64 PNG there to replace it.");
            return true;
        }
        return false;
    }

    /**
     * Copies {@code configurations/<fileName>} (or its {@code configurations/ru/}
     * variant when Russian is explicitly selected) to {@code target}, verbatim.
     */
    public static boolean copyConfigResource(String fileName, File target) {
        if (target != null && target.isFile()) {
            return false;
        }
        String base = "configurations/";
        if ("ru".equals(HaswellCoreLang.language())) {
            if (copyResource(base + "ru/" + fileName, target)) {
                return true;
            }
        }
        return copyResource(base + fileName, target);
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
            }
        }
    }

    private HaswellCoreFiles() {
    }
}
