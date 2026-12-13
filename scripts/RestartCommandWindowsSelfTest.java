import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Exercises the actual cmd.exe launch used for restart scripts on Windows. */
public final class RestartCommandWindowsSelfTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("HaswellCore restart with spaces & ");
        File script = root.resolve("restart target.bat").toFile();
        File marker = root.resolve("restart launched.txt").toFile();
        try {
            String body = "@echo off\r\n>\"" + marker.getAbsolutePath() + "\" echo launched\r\n";
            Files.write(script.toPath(), body.getBytes(StandardCharsets.US_ASCII));

            Method commandBuilder = Class.forName("org.spigotmc.RestartCommand")
                    .getDeclaredMethod("windowsRestartCommand", File.class);
            commandBuilder.setAccessible(true);
            ProcessBuilder builder = (ProcessBuilder) commandBuilder.invoke(null, script);
            List<String> command = builder.command();
            Process starter = builder.start();
            if (!starter.waitFor(10L, TimeUnit.SECONDS)) {
                starter.destroy();
                throw new AssertionError("cmd.exe did not finish invoking the restart script: command=" + command);
            }

            long deadline = System.currentTimeMillis() + 5000L;
            while (!marker.isFile() && System.currentTimeMillis() < deadline) {
                Thread.sleep(50L);
            }
            if (!marker.isFile()) {
                throw new AssertionError("Restart script was not launched from a path containing spaces and '&': "
                        + "command=" + command + ", exit=" + starter.exitValue());
            }
            Thread.sleep(200L); // let cmd.exe release the batch file before fixture cleanup
            System.out.println("PASS Windows restart script launches from a path containing spaces and '&'");
        } finally {
            deleteRecursively(root.toFile());
        }
    }

    private static void deleteRecursively(File file) throws IOException {
        if (!file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        if (!file.delete() && file.exists()) {
            throw new IOException("Could not delete Windows restart test fixture " + file);
        }
    }
}
