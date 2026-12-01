# IceravenX

Planned LSPosed enhancements for Iceraven 2.52.0 (`io.github.forkmaintainers.iceraven`) and an optional independent WebExtension. Native package: `io.github.mikeyphw.iceravenx`.

**M00 foundation source.** Core contains the native hook runtime, companion settings, compatibility admission, recovery and routing primitives. Hosted Android build and actual LSPosed device acceptance are separate; no M07A or WebExtension functionality is claimed. See [the roadmap](docs/ROADMAP.md), [architecture](docs/ARCHITECTURE.md) and [CI policy](docs/CI.md).

Local lightweight validation: `python3 -B tools/qa.py fast`. Android Gradle builds and comprehensive suites run in hosted CI for active components. Devtool configuration is `.devtool.toml`; upstream provenance is in `docs/DEVTOOL.md`.

The supplied Iceraven APK is admitted by its exact digest, not just its version string. See [compatibility and device acceptance](docs/M00-FOUNDATION.md).
