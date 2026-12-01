# IceravenX

Planned LSPosed enhancements for Iceraven 2.52.0 (`io.github.forkmaintainers.iceraven`) and an optional independent WebExtension. Native package: `io.github.mikeyphw.iceravenx`.

**0.3.0 — B03 Advanced downloads + URL routing.** Core includes M00, M07A, M01 and M07B source. M00 and M07A are merged with hosted CI and CI24 green. See [B03 usage, promise evidence and limits](docs/B03-DOWNLOADS-ROUTING.md) and [M07A](docs/M07A-APP-LINKS.md). B03 hosted build and actual LSPosed device acceptance remain independent pending gates; WebExtension is planned. See [roadmap](docs/ROADMAP.md), [architecture](docs/ARCHITECTURE.md) and [CI policy](docs/CI.md).

Local lightweight validation: `python3 -B tools/qa.py fast`. Android Gradle builds and comprehensive suites run in hosted CI for active components. Devtool configuration is `.devtool.toml`; upstream provenance is in `docs/DEVTOOL.md`.

The supplied Iceraven APK is admitted by its exact digest, not just its version string. See [compatibility and device acceptance](docs/M00-FOUNDATION.md).
