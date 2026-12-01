# IceravenX

Planned LSPosed enhancements for Iceraven 2.52.0 (`io.github.forkmaintainers.iceraven`) and an optional independent WebExtension. Native package: `io.github.mikeyphw.iceravenx`.

**0.5.0 — B05 Advanced tabs and workspaces.** M00, M07A, M01, M07B, W00 and W01 are merged and hosted-qualified. B05 adds native workspace organization, tab protection, safe snapshots and M07B workspace dispatch. See [M02 usage and limitations](docs/M02-WORKSPACES.md), [B04](docs/B04-WEBEXTENSION.md), [roadmap](docs/ROADMAP.md) and [CI](docs/CI.md). The independent WebExtension remains 0.4.0; signing, B05 hosted checks and actual device acceptance are separate.

Local lightweight validation: `python3 -B tools/qa.py fast`. Android Gradle builds and comprehensive suites run in hosted CI for active components. Devtool configuration is `.devtool.toml`; upstream provenance is in `docs/DEVTOOL.md`.

The supplied Iceraven APK is admitted by its exact digest, not just its version string. See [compatibility and device acceptance](docs/M00-FOUNDATION.md).
