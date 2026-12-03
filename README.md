# IceravenX

Planned LSPosed enhancements for Iceraven 2.52.0 (`io.github.forkmaintainers.iceraven`) and an optional independent WebExtension. Native package: `io.github.mikeyphw.iceravenx`.

**0.9.0 — B09 Gecko settings and performance diagnostics source candidate.** B01–B07 are merged and hosted-qualified (10/15). B08 is merged, CI24 passed; required CI remains unverified. B09 adds typed reversible Gecko overrides and optional bounded performance reports. See [B09 usage and limitations](docs/B09-GECKO-DIAGNOSTICS.md), [B08](docs/B08-MEDIA.md), [roadmap](docs/ROADMAP.md) and [CI](docs/CI.md). Hosted checks, signing and actual device acceptance remain separate.

Local lightweight validation: `python3 -B tools/qa.py fast`. Android Gradle builds and comprehensive suites run in hosted CI for active components. Devtool configuration is `.devtool.toml`; upstream provenance is in `docs/DEVTOOL.md`.

The supplied Iceraven APK is admitted by its exact digest, not just its version string. See [compatibility and device acceptance](docs/M00-FOUNDATION.md).

B10/M11 consolidates the [security and release-candidate audit](docs/M11-SECURITY-RELEASE.md). The device acceptance roster is available with `python3 -B -m tools.acceptance plan`; no public release or device acceptance is implied by source delivery.

[B10-HF02 and UX01](docs/UX01-SHARED-PRESENTATION.md) add targeted hosted plugin-resolution recovery and shared presentation primitives. Full screen redesigns and device acceptance remain separate.

UX02 adds a [native Iceraven Settings → General entry](docs/UX02-NATIVE-SETTINGS.md) with a reviewed activation/feature editor and standalone companion fallback, subject to exact target/runtime admission.

UX03 adds a [searchable companion dashboard and section navigation](docs/UX03-COMPANION.md), retaining existing feature editors and explicit recovery controls.
