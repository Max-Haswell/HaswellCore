import io.github.haswellcore.util.HaswellCoreUpdatePolicy;

/** Offline regression test for parsing HaswellCore vN release tags and GitHub redirect URLs. */
public final class HaswellCoreUpdatePolicySelfTest {
    private HaswellCoreUpdatePolicySelfTest() {
    }

    public static void main(String[] args) {
        expectNumber(126, "plain release tag", "v126");
        expectNumber(126, "manifest implementation version", "1.7.10-haswellcore-v126");
        expectNumber(-1, "development build is not a release", "1.7.10-arena-feature-abc123");
        expectNumber(-1, "null version is unknown", null);
        expectNumber(-1, "non-numeric tag is rejected", "v126-rc1");

        expectTag("v127", "latest-release redirect",
                "https://github.com/Max-Haswell/HaswellCore/releases/tag/v127");
        expectTag(null, "releases listing is not a tag redirect",
                "https://github.com/Max-Haswell/HaswellCore/releases");
        expectTag(null, "another repository is rejected",
                "https://github.com/Max-Haswell/Other/releases/tag/v127");
        expectTag(null, "non-numeric release tag is rejected",
                "https://github.com/Max-Haswell/HaswellCore/releases/tag/preview-v127");
        expectTag(null, "non-HTTPS redirect is rejected",
                "http://github.com/Max-Haswell/HaswellCore/releases/tag/v127");
        expectTag(null, "malformed URL is rejected", "not a URL");

        expect(true, "newer release is available",
                HaswellCoreUpdatePolicy.isUpdateAvailable("1.7.10-haswellcore-v126", "v127"));
        expect(false, "same release is up to date",
                HaswellCoreUpdatePolicy.isUpdateAvailable("1.7.10-haswellcore-v126", "v126"));
        expect(false, "older release is not an update",
                HaswellCoreUpdatePolicy.isUpdateAvailable("1.7.10-haswellcore-v126", "v125"));
        expect(false, "development builds are not compared",
                HaswellCoreUpdatePolicy.isUpdateAvailable("1.7.10-arena-feature-abc123", "v127"));
        expect(false, "invalid remote tags are not compared",
                HaswellCoreUpdatePolicy.isUpdateAvailable("1.7.10-haswellcore-v126", "latest"));

        System.out.println("HASWELLCORE UPDATE POLICY OK");
    }

    private static void expectNumber(int expected, String description, String version) {
        int actual = HaswellCoreUpdatePolicy.releaseNumber(version);
        if (expected != actual) {
            throw new AssertionError(description + ": expected " + expected + " but got " + actual);
        }
    }

    private static void expectTag(String expected, String description, String url) {
        String actual = HaswellCoreUpdatePolicy.latestReleaseTagFromUrl(url);
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(description + ": expected " + expected + " but got " + actual);
        }
    }

    private static void expect(boolean expected, String description, boolean actual) {
        if (expected != actual) {
            throw new AssertionError(description + ": expected " + expected + " but got " + actual);
        }
    }
}
