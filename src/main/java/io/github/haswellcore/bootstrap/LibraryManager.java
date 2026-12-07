package io.github.haswellcore.bootstrap;

import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.CodeSource;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class LibraryManager {

    /**
     * The {@code libraries} folder next to the server jar, where every library is verified, downloaded
     * and loaded from. The JVM resolves the jar's {@code Class-Path} against the jar's own folder, not the
     * working directory, so this is the only place a downloaded library can be picked up from.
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

    /** Where {@code group:artifact:version} sits under a library root, and under a maven repo. */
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

    public static void downloadMavenLibraries(Path baseDir, String[] repos, String... libraries) throws InterruptedException {
        if (repos.length == 0) {
            throw new IllegalArgumentException("A repo url list must be provided");
        }

        URI[] reposUri = new URI[repos.length];
        for (int i = 0; i < repos.length; i++) {
            reposUri[i] = URI.create(repos[i]);
        }

        // HaswellCore (#133/#138): named daemon threads - thread dumps stay readable
        // while libraries are being fetched, and a hung download can no longer block JVM exit.
        // A hand-rolled ThreadFactory on purpose: this class runs on the bootstrap classpath
        // BEFORE the server libraries (Guava included) are downloaded and loaded, so referencing
        // com.google.common here throws NoClassDefFoundError at startup (broke the v28 smoke test).
        final AtomicInteger loaderThreadCount = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(libraries.length, 16), new ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "HaswellCore Library Loader - " + loaderThreadCount.getAndIncrement());
                thread.setDaemon(true);
                return thread;
            }
        });
        List<DownloadTask<Boolean>> tasks = new ArrayList<>(libraries.length);
        for (String library : libraries) {
            tasks.add(makeMavenDownloadTask(baseDir, reposUri, library));
        }

        DownloadProgressBar progressBar = new DownloadProgressBar(tasks);
        progressBar.start();
        List<Future<Boolean>> futures = pool.invokeAll(tasks);
        progressBar.finish();

        boolean failed = false;
        for (Future<Boolean> future : futures) {
            try {
                future.get();
            } catch (ExecutionException e) {
                failed = true;
                e.printStackTrace();
            }
        }

        pool.shutdown();

        if (failed) {
            throw new RuntimeException("Failed to download one or more essential files for the server, check your logs for more information");
        }
    }

    private static DownloadTask<Boolean> makeMavenDownloadTask(Path baseDir, URI[] repos, String library) {
        return new DownloadTask<Boolean>() {
            final String jarRelativeName = relativeJarPath(library);
            final Path jarFile = baseDir.resolve(jarRelativeName).normalize().toAbsolutePath();
            final Path checksumFie = baseDir.resolve(jarRelativeName + ".md5").normalize().toAbsolutePath();
            boolean complete;
            CountableInputStream countableInputStream;
            AtomicInteger counter;

            @Override
            public double getProgress() {
                if (complete) {
                    return 100;
                } else if (countableInputStream != null) {
                    return countableInputStream.getPercentage();
                } else {
                    return 0;
                }
            }

            @Override
            public boolean isInProgress() {
                return !complete && countableInputStream != null;
            }

            @Override
            public String displayName() {
                return jarFile.getFileName().toString();
            }

            @Override
            public void offerFinishCounter(AtomicInteger counter) {
                this.counter = counter;
            }

            @Override
            public Boolean call() throws Exception {
                boolean keepLocal = keepModifiedLibraries();
                if (Files.isRegularFile(jarFile) && Files.isRegularFile(checksumFie)) {
                    String checksum = String.join("", Files.readAllLines(checksumFie));
                    if (checksum.equals("skip")) {
                        return false;
                    }

                    MessageDigest digest = MessageDigest.getInstance("MD5");
                    if (checksum.equalsIgnoreCase(encodeHex(digest.digest(Files.readAllBytes(jarFile))))) {
                        return false;
                    }
                    if (keepLocal) {
                        // warn mode keeps the locally modified copy on purpose (launchers
                        // patch libraries in place); refresh the record so the next start
                        // matches silently instead of warning about an unfixable mismatch
                        recordLocalChecksum(jarFile, checksumFie);
                        return false;
                    }
                } else if (keepLocal && Files.isRegularFile(jarFile)) {
                    // no record yet: write one from the local file instead of warning
                    recordLocalChecksum(jarFile, checksumFie);
                    return false;
                }

                List<Exception> downloadErrors = new ArrayList<>();
                URL file = null;
                for (URI repo : repos) {
                    try {
                        MessageDigest digest = MessageDigest.getInstance("MD5");
                        URI uriPath = repo.resolve(jarRelativeName).normalize();
                        file = uriPath.toURL();
                        HttpURLConnection connection = (HttpURLConnection) file.openConnection();
                        connection.setConnectTimeout(10000);
                        connection.setReadTimeout(10000);
                        connection.setRequestMethod("GET");
                        connection.connect();
                        int responseCode = connection.getResponseCode();
                        if (responseCode >= 200 && responseCode <= 399) {
                            try (DigestInputStream in = new DigestInputStream(countableInputStream =
                                    new CountableInputStream(connection.getInputStream(), connection.getContentLength()), digest)) {
                                Files.createDirectories(jarFile.getParent());
                                Files.copy(in, jarFile, StandardCopyOption.REPLACE_EXISTING);
                                Files.copy(new ByteArrayInputStream(encodeHex(digest.digest()).getBytes(StandardCharsets.UTF_8)),
                                        checksumFie, StandardCopyOption.REPLACE_EXISTING);
                            }
                        } else {
                            throw new IOException(String.format("Bad response (%s) from %s", connection.getResponseMessage(), file));
                        }
                        connection.disconnect();
                        complete = true;
                        counter.incrementAndGet();
                        return true;
                    } catch (MalformedURLException | NoSuchAlgorithmException e) {
                        throw new RuntimeException("An exception that should never happen actually happened", e);
                    } catch (IOException e) {
                        e.addSuppressed(new IOException("Unable to download from url " + file));
                        downloadErrors.add(e);
                    }
                }
                System.out.println("The following errors happened while trying to download " + jarFile.getFileName());
                for (Exception error : downloadErrors) {
                    error.printStackTrace();
                }
                throw new IllegalStateException("Unable to download " + jarFile.getFileName());
            }
        };
    }

    public static boolean checkIntegrity(Path libraryRoot, String[] neededLibraries) throws IOException, NoSuchAlgorithmException {
        for (String neededLibrary : neededLibraries) {
            final String jarRelativeName = relativeJarPath(neededLibrary);
            final Path jarFile = libraryRoot.resolve(jarRelativeName).normalize().toAbsolutePath();
            final Path checksumFie = libraryRoot.resolve(jarRelativeName + ".md5").normalize().toAbsolutePath();
            if (Files.isRegularFile(jarFile) && Files.isRegularFile(checksumFie)) {
                String checksum = String.join("", Files.readAllLines(checksumFie));
                if (checksum.equals("skip")) {
                    System.out.println("[HaswellCore] Skipping verification of " + neededLibrary);
                    continue;
                }

                MessageDigest digest = MessageDigest.getInstance("MD5");
                if (!checksum.equalsIgnoreCase(encodeHex(digest.digest(Files.readAllBytes(jarFile))))) {
                    if (keepModifiedLibraries()) {
                        // warn mode: the launcher (e.g. GravitLauncher's ServerWrapper via
                        // installAuthlib) intentionally rewrote this jar in place, so the
                        // record can never match again - refresh it silently and keep going
                        recordLocalChecksum(jarFile, checksumFie);
                        continue;
                    }
                    return false;
                }
            } else {
                return false;
            }

        }
        return true;
    }

    /**
     * Rewrites the local {@code .md5} record so that it matches the file that actually
     * exists. Used in {@code warn} mode only, where a locally modified copy is kept on
     * purpose: launchers such as GravitLauncher patch libraries in place (ServerWrapper's
     * installAuthlib rewrites the vanilla server jar), so the record written at download
     * time can never match again, and warning about it on every start only trains the
     * admin to ignore real problems. The record now describes reality; {@code strict}
     * mode is untouched and still treats any mismatch as corruption to re-download.
     */
    private static void recordLocalChecksum(Path jarFile, Path checksumFile) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            String checksum = encodeHex(digest.digest(Files.readAllBytes(jarFile)));
            Files.createDirectories(checksumFile.getParent());
            Files.write(checksumFile, checksum.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable recordFailed) {
            // best effort: a read-only directory just means the next start tries again
        }
    }

    /** Whether the previous start already announced the auto-detected warn policy. */
    private static final AtomicBoolean AUTO_WARN_ANNOUNCED = new AtomicBoolean(false);

    /**
     * Whether this JVM was started through GravitLauncher's ServerWrapper - its jar sits on the
     * system classpath, so the marker class resolves without initialising it (initialize=false:
     * ServerWrapper's static init would be wrong this early in the boot).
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

    /**
     * Whether locally modified libraries are kept instead of being re-downloaded.
     *
     * <p>Controlled by the {@code haswellcore.libraryIntegrity} system property (or {@code inject.properties}):
     * {@code strict} (the default) re-downloads anything whose checksum no longer matches, so a corrupt
     * file repairs itself on the next start; {@code warn} only fetches the files that are missing, keeps
     * modified ones and refreshes their checksum record in place, so the mismatch never repeats and the
     * console stays clean. A per-library escape hatch also exists: a {@code .md5} file containing {@code skip}.</p>
     *
     * <p>When the property is not set at all and the JVM runs under GravitLauncher's ServerWrapper
     * (detected by the marker class above), the policy defaults to {@code warn} on its own: ServerWrapper's
     * installAuthlib repacks the vanilla server jar in place, so a strict core would re-download it and
     * silently undo the AuthLib patch on every restart. The auto-detected choice is announced once in the
     * log; an explicit {@code strict} in the property (or {@code inject.properties}) always wins.</p>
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

    //==================================================================================================================
    // From https://stackoverflow.com/a/58118078
    //==================================================================================================================
    private static final char[] LOOKUP_TABLE_LOWER = new char[]{0x30, 0x31, 0x32, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38, 0x39, 0x61, 0x62, 0x63, 0x64, 0x65, 0x66};
    private static final char[] LOOKUP_TABLE_UPPER = new char[]{0x30, 0x31, 0x32, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38, 0x39, 0x41, 0x42, 0x43, 0x44, 0x45, 0x46};

    public static String encodeHex(byte[] byteArray, boolean upperCase, ByteOrder byteOrder) {

        // our output size will be exactly 2x byte-array length
        final char[] buffer = new char[byteArray.length * 2];

        // choose lower or uppercase lookup table
        final char[] lookup = upperCase ? LOOKUP_TABLE_UPPER : LOOKUP_TABLE_LOWER;

        int index;
        for (int i = 0; i < byteArray.length; i++) {
            // for little endian we count from last to first
            index = (byteOrder == ByteOrder.BIG_ENDIAN) ? i : byteArray.length - i - 1;

            // extract the upper 4 bit and look up char (0-A)
            buffer[i << 1] = lookup[(byteArray[index] >> 4) & 0xF];
            // extract the lower 4 bit and look up char (0-A)
            buffer[(i << 1) + 1] = lookup[(byteArray[index] & 0xF)];
        }
        return new String(buffer);
    }

    public static String encodeHex(byte[] byteArray) {
        return encodeHex(byteArray, false, ByteOrder.BIG_ENDIAN);
    }
    //==================================================================================================================

    public static class CountableInputStream extends FilterInputStream {

        private final long size;
        private long readCount = 0;

        public double getPercentage() {
            if (size > 1) {
                return ((readCount * 100.0) / size);
            } else {
                return 0;
            }
        }

        public CountableInputStream(InputStream in, long size) {
            super(in);
            this.size = size;
        }

        @Override
        public int read() throws IOException {
            int count = in.read();
            if (count >= 0) {
                readCount++;
            }

            return count;
        }

        @Override
        public int read(@NotNull byte[] b) throws IOException {
            int count = in.read(b);
            if (count > 0) {
                readCount += count;
            }

            return count;
        }

        @Override
        public int read(@NotNull byte[] b, int off, int len) throws IOException {
            int count = in.read(b, off, len);

            if (count > 0) {
                readCount += count;
            }

            return count;
        }

        @Override
        public long skip(long n) throws IOException {
            long count = in.skip(n);
            if (count > 0) {
                readCount += count;
            }

            return count;
        }


        @Override
        public synchronized void reset() throws IOException {
            in.reset();
            readCount = size - in.available();
        }
    }

    public interface DownloadTask<T> extends Callable<T>, ProgressiveObject {
    }
}
