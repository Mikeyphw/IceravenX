# UX01 — Shared presentation foundation (with B10-HF02)

The original M00–M11 / W00–W03 feature contracts remain in force. UX01 is a foundation, not the later UX02 browser-injected screen redesign, UX03 complete companion redesign or UX08 WebExtension redesign. No configuration, hook admission, LSPosed scope, permission, transfer, private-mode, Gecko, or signing boundary is changed.

## B10-HF02

PR #10, exact head `6980eed287a46b911365b54a61fc37e34bc1df71`: required CI run 47018086038 failed resolving the Kotlin Compose 2.4.21 plugin before any build tasks. The independent CI24 run 47018086104 compiled the same source and passed the JVM tests with the same dependency versions. Retain the Gradle distribution SHA, dependencies and required workflows. The hosted runner retries **only** the exact configuration-stage plugin/artifact failure, with at most two delayed attempts (15 and 30 seconds); no retry after any task starts, on unrelated or ambiguous failures, or after the budget. Original output and the final process exit are retained. It never runs local Gradle. Hosted build, lint, candidate signature and required-CI acceptance are still required.

## Shared UI contract

- Semantic roles: system light/dark, dynamic Material color in the companion when supported; injected platform views retain the actual browser context and theme; Web uses browser system colors including forced-color support. Status always has text. No theme is forced onto the browser or web content.
- Metric scale: 4/8/12/16/20/24 layout units and at least 48 dp/CSS px for reviewed action targets. Web tokens use rem with a 48 px lower bound, preserving text and viewport scaling. Existing controls remain reachable with wrapping and scrolling.
- Navigation: explicit stable identities for Overview, Activation, Features, App links, Downloads & routing, Appearance, Media, Gecko & diagnostics, Recovery. Only destinations with current valid configuration are offered when connected; Overview, Activation, Features and Recovery stay available otherwise. The reference companion section menu jumps in the current scroll content without destroying reviewed drafts or adding any external routes. Existing forms, callbacks and destructive confirmations remain in place.
- Reusable components: `IcxTheme`, `IcxTopBar`, `IcxSection`, `IcxHeading`, `IcxConnectionCard`, `IcxNotice`, `IcxToggleRow`, `IcxConfirmDialog`; native browser `NativeUiComponents` uses only Android platform views (no Compose in injected processes); Web token stylesheet shared by existing popup and options. Workspace, extension and media panels adopt shared layout and button primitives without changing the underlying action wrappers.
- Connection status distinguishes connected, unavailable configuration and disconnected; it is not runtime activation evidence. Version label is read from the installed package instead of a stale hard-coded version.

## Verification

The Python regression suite exercises actual fake Gradle subprocesses (success, bounded retry, exhausted retry, task-start refusal, unrelated failure, ambiguous exit) and shared presentation contracts. The existing FoundationCases JVM roster covers the new route order, visibility, offset boundaries and status model. The existing Web behavioral and XPI gates remain unchanged, with the CSS bytes included in the new unsigned package. Device acceptance must check the actual Compose menu and scroll positions, draft preservation, unavailable/recovery states, native view controls and accessibility, 320dp portrait, landscape, large font, light/dark, and browser WebExtension rendering. No source test, browser fixture, or syntax parse proves actual Android/Gecko/Vector behavior.
