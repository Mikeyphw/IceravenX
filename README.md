# IceravenX

Planned LSPosed enhancements for Iceraven 2.52.0 (`io.github.forkmaintainers.iceraven`) and an optional independent WebExtension. Native package: `io.github.mikeyphw.iceravenx`.

**0.7.0 — B07 Extension management source candidate.** B01–B06 are merged and hosted-qualified (9/15). B07 adds a native extension dashboard, profiles, favorites, permission inspection and reviewed enable/disable with live state checks. See [B07 usage and limitations](docs/B07-EXTENSIONS.md), [B06](docs/B06-APPEARANCE.md), [roadmap](docs/ROADMAP.md) and [CI](docs/CI.md). B07 hosted checks, signing and actual device acceptance remain separate.

Local lightweight validation: `python3 -B tools/qa.py fast`. Android Gradle builds and comprehensive suites run in hosted CI for active components. Devtool configuration is `.devtool.toml`; upstream provenance is in `docs/DEVTOOL.md`.

The supplied Iceraven APK is admitted by its exact digest, not just its version string. See [compatibility and device acceptance](docs/M00-FOUNDATION.md).
