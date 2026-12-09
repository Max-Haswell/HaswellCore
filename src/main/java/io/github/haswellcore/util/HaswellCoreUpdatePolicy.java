package io.github.haswellcore.util;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure version/tag parsing for the HaswellCore GitHub Releases update check. */
public final class HaswellCoreUpdatePolicy {
    private static final Pattern RELEASE_NUMBER = Pattern.compile("(?:^|[-/])v([0-9]+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern RELEASE_TAG = Pattern.compile("v[0-9]+", Pattern.CASE_INSENSITIVE);
    private static final String RELEASE_TAG_PATH = "/Max-Haswell/HaswellCore/releases/tag/";

    private HaswellCoreUpdatePolicy() {
    }

    /** Returns the numeric vN release suffix, or -1 for development/unknown versions. */
    public static int releaseNumber(String version) {
        if (version == null) {
            return -1;
        }
        Matcher matcher = RELEASE_NUMBER.matcher(version.trim());
        if (!matcher.find()) {
            return -1;
        }
        try {
            return Integer.parseInt(matcher.group(1));
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    /** True only when both versions are numeric vN releases and latest is newer than current. */
    public static boolean isUpdateAvailable(String currentVersion, String latestReleaseTag) {
        int current = releaseNumber(currentVersion);
        int latest = releaseNumber(latestReleaseTag);
        return current >= 0 && latest > current;
    }

    /**
     * Extracts a numeric release tag from GitHub's redirect target for {@code /releases/latest}.
     * Refuses non-HTTPS or non-repository URLs so a changed redirect cannot be mistaken for a release.
     */
    public static String latestReleaseTagFromUrl(String resolvedUrl) {
        if (resolvedUrl == null) {
            return null;
        }
        try {
            URL url = new URL(resolvedUrl);
            if (!"https".equalsIgnoreCase(url.getProtocol())
                    || !"github.com".equalsIgnoreCase(url.getHost())) {
                return null;
            }
            String path = url.getPath();
            if (!path.regionMatches(true, 0, RELEASE_TAG_PATH, 0, RELEASE_TAG_PATH.length())) {
                return null;
            }
            String tag = path.substring(RELEASE_TAG_PATH.length());
            return RELEASE_TAG.matcher(tag).matches() ? tag : null;
        } catch (MalformedURLException ignored) {
            return null;
        }
    }
}
