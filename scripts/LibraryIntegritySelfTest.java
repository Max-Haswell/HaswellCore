import io.github.haswellcore.bootstrap.LibraryManager;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;

/** Small runtime check for the offline archive's missing, valid, and modified-file paths. */
public final class LibraryIntegritySelfTest {
    private static final String COORDINATE = "selftest:example-library:1.0";

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("haswellcore-library-integrity-");
        String originalPolicy = System.getProperty("haswellcore.libraryIntegrity");
        try {
            System.setProperty("haswellcore.libraryIntegrity", "strict");
            List<String> missing = LibraryManager.findIntegrityProblems(root, new String[]{COORDINATE});
            if (missing.size() != 2 || !contains(missing, "missing JAR:") || !contains(missing, "missing checksum:")) {
                throw new AssertionError("Missing JAR/sidecar were not both reported: " + missing);
            }

            Path jar = LibraryManager.resolveJar(root, COORDINATE);
            Path checksum = Paths.get(jar.toString() + ".md5");
            Files.createDirectories(jar.getParent());
            byte[] contents = "self-test library bytes".getBytes(StandardCharsets.UTF_8);
            Files.write(jar, contents);
            Files.write(checksum, md5(contents).getBytes(StandardCharsets.UTF_8));
            if (!LibraryManager.findIntegrityProblems(root, new String[]{COORDINATE}).isEmpty()) {
                throw new AssertionError("A matching archive-style MD5 sidecar did not validate");
            }

            Files.write(checksum, "00000000000000000000000000000000".getBytes(StandardCharsets.UTF_8));
            List<String> strictMismatch = LibraryManager.findIntegrityProblems(root, new String[]{COORDINATE});
            if (strictMismatch.size() != 1 || !strictMismatch.get(0).startsWith("checksum mismatch:")) {
                throw new AssertionError("Strict mode did not report the checksum mismatch: " + strictMismatch);
            }
            if (!Arrays.equals(contents, Files.readAllBytes(jar))) {
                throw new AssertionError("Strict mode modified or replaced the local JAR");
            }

            System.setProperty("haswellcore.libraryIntegrity", "warn");
            if (!LibraryManager.findIntegrityProblems(root, new String[]{COORDINATE}).isEmpty()) {
                throw new AssertionError("Warn mode did not keep an existing locally modified JAR");
            }
            if (!Arrays.equals(contents, Files.readAllBytes(jar))
                    || !md5(contents).equals(new String(Files.readAllBytes(checksum), StandardCharsets.UTF_8))) {
                throw new AssertionError("Warn mode must keep the JAR and refresh only its MD5 sidecar");
            }

            System.out.println("Library integrity self-test passed: missing files fail, valid sidecars pass, and checksum mismatches never replace a JAR.");
        } finally {
            if (originalPolicy == null) {
                System.clearProperty("haswellcore.libraryIntegrity");
            } else {
                System.setProperty("haswellcore.libraryIntegrity", originalPolicy);
            }
        }
    }

    private static boolean contains(List<String> problems, String prefix) {
        for (String problem : problems) {
            if (problem.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static String md5(byte[] bytes) throws Exception {
        return LibraryManager.encodeHex(MessageDigest.getInstance("MD5").digest(bytes));
    }

    private LibraryIntegritySelfTest() {
    }
}
