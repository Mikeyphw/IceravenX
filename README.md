# IceravenX

Planned LSPosed enhancements for Iceraven 2.52.0 (`io.github.forkmaintainers.iceraven`) and an optional independent WebExtension. Native package: `io.github.mikeyphw.iceravenx`.

**0.4.0 — B04 WebExtension foundation and Link Collector.** Core M00, M07A and B03 (M01/M07B) are merged and hosted-qualified. The B04 candidate adds an independent GeckoView 159 MV2 extension and explicit user-reviewed companion imports. See [B04 usage and limitations](docs/B04-WEBEXTENSION.md), [B03](docs/B03-DOWNLOADS-ROUTING.md), [roadmap](docs/ROADMAP.md) and [CI](docs/CI.md). The automatic native bridge is unavailable; signed installation, hosted B04 build and device acceptance are separate.

Local lightweight validation: `python3 -B tools/qa.py fast`. Android Gradle builds and comprehensive suites run in hosted CI for active components. Devtool configuration is `.devtool.toml`; upstream provenance is in `docs/DEVTOOL.md`.

The supplied Iceraven APK is admitted by its exact digest, not just its version string. See [compatibility and device acceptance](docs/M00-FOUNDATION.md).
