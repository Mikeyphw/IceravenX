# IceravenX

Planned LSPosed enhancements for Iceraven 2.52.0 (`io.github.forkmaintainers.iceraven`) and an optional independent WebExtension. Native package: `io.github.mikeyphw.iceravenx`.

**0.8.0 — B08 media integration and webpage toolkit source candidate.** B01–B07 are merged and hosted-qualified (10/15). B08 adds an opt-in native media dashboard and independent webpage media controls, with explicit reviewed external-player handoff. See [B08 usage and limitations](docs/B08-MEDIA.md), [B07](docs/B07-EXTENSIONS.md), [roadmap](docs/ROADMAP.md) and [CI](docs/CI.md). B08 hosted checks, signing and actual device acceptance remain separate.

Local lightweight validation: `python3 -B tools/qa.py fast`. Android Gradle builds and comprehensive suites run in hosted CI for active components. Devtool configuration is `.devtool.toml`; upstream provenance is in `docs/DEVTOOL.md`.

The supplied Iceraven APK is admitted by its exact digest, not just its version string. See [compatibility and device acceptance](docs/M00-FOUNDATION.md).
