package dev.franfran.snekplate;

import com.google.gson.Gson;
import org.semver4j.Semver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** A published Snekplate release that this platform can install. */
record SnekplateUpdate(String version, String sha256, boolean prerelease) {
    private record Release(String tag_name, boolean draft, boolean prerelease, Asset[] assets) {}
    private record Asset(String name, String digest) {}

    private static boolean valid(String version) {
        // Only accept version strings safe to use as a directory and GitHub tag.
        return version != null && version.matches("[0-9][0-9A-Za-z.-]{0,99}") && Semver.isValid(version);
    }

    private static boolean validChecksum(String sha256) {
        return sha256 != null && sha256.matches("[0-9a-f]{64}");
    }

    static boolean newer(String candidate, String current) {
        return valid(candidate) && new Semver(candidate).isGreaterThan(current);
    }

    private static SnekplateUpdate of(String version, String sha256, boolean prerelease) {
        return new SnekplateUpdate(version, sha256, prerelease || !new Semver(version).getPreRelease().isEmpty());
    }

    static SnekplateUpdate pinned(String target) {
        return of(SnekplateRelease.VERSION, SnekplateRelease.SHA256.get(target), false);
    }

    /**
     * The release to run given the saved settings. A picked release always wins. Otherwise a saved
     * update applies until the plugin pins something at least as new.
     */
    static SnekplateUpdate active(String version, String sha256, boolean picked, String target) {
        if (!valid(version) || !validChecksum(sha256) || version.equals(SnekplateRelease.VERSION)
                || !picked && !newer(version, SnekplateRelease.VERSION)) {
            return pinned(target);
        }
        return of(version, sha256, false);
    }

    /** Every release with a verifiable archive for {@code target}, newest version first. */
    static List<SnekplateUpdate> available(String json, String target) {
        var found = new ArrayList<SnekplateUpdate>();
        for (Release release : new Gson().fromJson(json, Release[].class)) {
            if (release.draft || release.tag_name == null || !release.tag_name.startsWith("v")
                    || release.assets == null) continue;
            String version = release.tag_name.substring(1);
            if (!valid(version)) continue;
            String name = SnekplateRelease.archiveName(version, target);
            for (Asset asset : release.assets) {
                if (name.equals(asset.name) && asset.digest != null && asset.digest.startsWith("sha256:")
                        && validChecksum(asset.digest.substring(7))) {
                    found.add(of(version, asset.digest.substring(7), release.prerelease));
                    break;
                }
            }
        }
        found.sort(Comparator.comparing((SnekplateUpdate release) -> new Semver(release.version)).reversed());
        return found;
    }

    /** The newest stable release after {@code current}, from a list sorted newest first. */
    static Optional<SnekplateUpdate> latestStable(List<SnekplateUpdate> releases, String current) {
        return releases.stream().filter(r -> !r.prerelease && newer(r.version, current)).findFirst();
    }
}
