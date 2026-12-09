package io.github.haswellcore.util;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

/** Best-effort, non-blocking check for a newer HaswellCore GitHub release. */
public final class HaswellCoreUpdateChecker {
    private static final String RELEASES_URL = "https://github.com/Max-Haswell/HaswellCore/releases";
    private static final String LATEST_RELEASE_URL = RELEASES_URL + "/latest";
    private static final int CONNECT_TIMEOUT_MILLIS = 5000;
    private static final int READ_TIMEOUT_MILLIS = 5000;
    private static final AtomicBoolean STARTED = new AtomicBoolean(false);

    private HaswellCoreUpdateChecker() {
    }

    /** Starts at most one background check per server process; development builds are skipped. */
    public static void checkAsync(boolean enabled, final String currentVersion) {
        if (!enabled || HaswellCoreUpdatePolicy.releaseNumber(currentVersion) < 0
                || !STARTED.compareAndSet(false, true)) {
            return;
        }

        try {
            Thread checker = new Thread(new Runnable() {
                @Override
                public void run() {
                    check(currentVersion);
                }
            }, "HaswellCore update checker");
            checker.setDaemon(true);
            checker.start();
        } catch (SecurityException ignored) {
            // A restrictive server security manager may forbid background threads; boot still wins.
            STARTED.set(false);
        }
    }

    private static void check(String currentVersion) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(LATEST_RELEASE_URL).openConnection();
            connection.setRequestMethod("GET");
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
            connection.setReadTimeout(READ_TIMEOUT_MILLIS);
            connection.setUseCaches(false);
            connection.setRequestProperty("User-Agent", "HaswellCore/" + currentVersion);
            connection.setRequestProperty("Accept", "text/html");

            int status = connection.getResponseCode();
            if (status < HttpURLConnection.HTTP_OK || status >= HttpURLConnection.HTTP_MULT_CHOICE) {
                return;
            }

            String latestTag = HaswellCoreUpdatePolicy.latestReleaseTagFromUrl(
                    connection.getURL().toExternalForm());
            if (latestTag != null && HaswellCoreUpdatePolicy.isUpdateAvailable(currentVersion, latestTag)) {
                String currentRelease = "HaswellCore-v" + HaswellCoreUpdatePolicy.releaseNumber(currentVersion);
                System.out.println("[HaswellCore] Update available: HaswellCore-" + latestTag
                        + " (current: " + currentRelease + "). Visit " + RELEASES_URL);
            }
        } catch (IOException ignored) {
            // Update checks are informational. GitHub/network failures must never affect server startup.
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }
}
