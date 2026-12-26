# Vyper (Snekplate)

> **Alpha software.** This plugin is not on the JetBrains Marketplace and has no releases yet.
> Expect rough edges and breaking changes.

Vyper syntax highlighting, hover documentation, Go to Definition and Find Usages
for `.vy` and `.vyi` files in IntelliJ Platform IDEs 2026.1+.
[Snekplate](https://github.com/franfrandev/snekplate) resolves references within one file at a time.

## Install

1. Install **LSP4IJ** from the JetBrains Marketplace.
2. Download the plugin ZIP from the latest successful [CI run](https://github.com/franfrandev/intellij-snekplate/actions/workflows/ci.yml)
   (under **Artifacts**; requires a GitHub sign-in), or build it with `./gradlew buildPlugin`.
3. Open **Settings → Plugins → ⚙ → Install Plugin from Disk** and select the ZIP.
4. Open a Vyper file. If prompted, accept the Snekplate installation.

The plugin downloads the Snekplate 0.1.0-alpha.4 release archive for your platform from
GitHub and checks it against a SHA-256 checksum pinned in the plugin before extracting it.
Releases exist for x86-64 and ARM64 on Linux, macOS and Windows. On other platforms,
build Snekplate yourself and set its path in Settings.

## Which Snekplate runs?

It looks for Snekplate in this order.

1. The executable set in **Settings → Vyper (Snekplate)**.
2. `snekplate` on the IDE’s `PATH`.
3. The copy installed by the plugin.

**Managed release** in the same settings controls the third option.

- **Automatic** runs the release pinned in the plugin. Once a day the plugin checks for a newer
  stable release and offers to install it. It never offers a prerelease.
- **A specific release** can be any published version for your platform, including older ones and
  prereleases. The plugin keeps it and stops offering updates until you switch back to Automatic.

Downloads from the list are checked against the SHA-256 checksum GitHub publishes for the archive.
Restart Snekplate in LSP4IJ after changing the release.

To use your own build, enter its absolute executable path in Settings, apply
and restart Snekplate in LSP4IJ. Clear the field to return to the managed release.

## Development

Use JDK 21. Run `./gradlew runIde` to launch a sandbox with LSP4IJ 0.31.0,
`./gradlew buildPlugin` to create the ZIP in `build/distributions/`, or `./gradlew test`
to run the installer tests. Add `-PreleaseDir=<folder>` to also check the pinned
checksums against downloaded release archives.

**Updating the pinned release:** the [Bump Snekplate](.github/workflows/bump-snekplate.yml)
workflow runs daily and on demand. When Snekplate publishes a newer release, it checks
the archives against their `.sha256` files, runs the tests on them and opens a
`bump/snekplate-v<version>` pull request. It ignores prereleases once a stable
release is pinned. To bump by hand, run
`python3 scripts/bump_snekplate.py <version> <folder of the release's .sha256 files>`.

The workflow needs either **Settings → Actions → General → Allow GitHub Actions to create
and approve pull requests**, or a `SNEKPLATE_BUMP_TOKEN` secret holding a token with
contents and pull request write access. Only with the secret does CI also run on the
pull request it opens.

**Test local server changes** in the sandbox IDE, which has its own settings.

1. Run `cargo build --release --locked` in the Snekplate repository.
2. In the sandbox’s **Settings → Vyper (Snekplate)**, enter the absolute path
   to `target/release/snekplate` (`snekplate.exe` on Windows).
3. After each rebuild, restart Snekplate in LSP4IJ. Rebuilding the plugin alone
   does not update the server.

[Vyper logo](https://github.com/vyperlang/vyper/blob/master/docs/_static/logo.svg) resized under [Apache 2.0](src/main/resources/META-INF/vyper-LICENSE.txt).
