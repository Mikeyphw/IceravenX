# IceravenX

Planned LSPosed enhancements for Iceraven 2.52.0 (`io.github.forkmaintainers.iceraven`) and an optional independent WebExtension. Native package: `io.github.mikeyphw.iceravenx`.

**0.6.0 — B06 Native and webpage appearance.** M00, M07A, M01, M07B, W00, W01 and M02 are merged and hosted-qualified. B06 adds native appearance and gestures plus a WebExtension stylesheet editor, site rules and accessible gesture controls. See [B06 usage and limitations](docs/B06-APPEARANCE.md), [M02](docs/M02-WORKSPACES.md), [B04](docs/B04-WEBEXTENSION.md), [roadmap](docs/ROADMAP.md) and [CI](docs/CI.md). B06 hosted checks, signing and actual device acceptance are separate.

Local lightweight validation: `python3 -B tools/qa.py fast`. Android Gradle builds and comprehensive suites run in hosted CI for active components. Devtool configuration is `.devtool.toml`; upstream provenance is in `docs/DEVTOOL.md`.

The supplied Iceraven APK is admitted by its exact digest, not just its version string. See [compatibility and device acceptance](docs/M00-FOUNDATION.md).
