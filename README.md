# IceravenX

Planned LSPosed enhancements for Iceraven 2.52.0 (`io.github.forkmaintainers.iceraven`) and an optional independent WebExtension. Native package: `io.github.mikeyphw.iceravenx`.

**0.2.0 — M07A Advanced App Links Manager.** Core contains M00 and M07A source; M00 was merged with both hosted workflows green. Enable the module for Iceraven, leave safe mode explicitly, enable Advanced App Links, and use its companion profile settings. See [M07A usage and boundaries](docs/M07A-APP-LINKS.md). M07A hosted build and actual LSPosed device acceptance remain separate; WebExtension is planned. See [the roadmap](docs/ROADMAP.md), [architecture](docs/ARCHITECTURE.md) and [CI policy](docs/CI.md).

Local lightweight validation: `python3 -B tools/qa.py fast`. Android Gradle builds and comprehensive suites run in hosted CI for active components. Devtool configuration is `.devtool.toml`; upstream provenance is in `docs/DEVTOOL.md`.

The supplied Iceraven APK is admitted by its exact digest, not just its version string. See [compatibility and device acceptance](docs/M00-FOUNDATION.md).
