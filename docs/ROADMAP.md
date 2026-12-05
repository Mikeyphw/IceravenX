# IceravenX roadmap v1.0

Status: B01–B09 merged (14/15); B01–B07 and B09 fully hosted-qualified (12/15); B08 CI24 passed, required CI unverified. B10 M11 source candidate; device and release acceptance pending. 0/15 device-accepted. Automatic native WebExtension bridge remains unavailable pending verified embedder delegation. M03 and M08 retired. No public release authorization.

| Batch | ID | Name | Prerequisites |
|---|---|---|---|
| B01 | M00 | Foundation and compatibility | — |
| B02 | M07A | Advanced App Links Manager | M00 |
| B03 | M01 | Advanced download management | M00 |
| B03 | M07B | General URL routing | M00, M07A, M01 |
| B04 | W00 | Extension foundation and bridge feasibility | M00 |
| B04 | W01 | Link collector and batch operations | W00; M01/M07B for native handoff |
| B05 | M02 | Advanced tabs and workspaces | M00, M07B |
| B06 | M05 | Native appearance and gestures | M00, M02 |
| B06 | W02 | Webpage appearance and gestures | W00; M05 for coordination |
| B07 | M04 | Extension management | M00, W00 |
| B08 | M06 | Native media integration | M00 |
| B08 | W03 | Advanced webpage media toolkit | W00; M06 for integration |
| B09 | M09 | Advanced Gecko configuration | M00 |
| B09 | M10 | Performance and diagnostics | M00, M02, M04, M06, M09 |
| B10 | M11 | Consolidated security and release | All active predecessors |

## M00 — Foundation and compatibility
Source merged at 94e08928e623be996e9538282a47d808f01f17f8; PR 1 head ff2bc12e0ee6d8b24c221a191549b49483cd11a7 had required CI 46656094063 attempt 2 and CI24 46656094220 attempt 1 successful. Exact merged tree unchanged. Device acceptance pending; see [M00 evidence boundaries](M00-FOUNDATION.md).
Repository Gradle architecture; libxposed; exact APK/source correspondence; hook registry/lifecycle; named and DexKit resolution; per-feature capability registry; persistence/migrations; secure cross-process communication; Material 3 Expressive companion; independent activation; safe mode/crash recovery; structured diagnostics; shared routing primitives; Devtool and hosted CI; actual foundation qualification. Test authorized-process restriction, disable/restore, unknown versions, failure isolation, corrupt configuration and restart. Activate Core CI only with real build inputs and tests.

**M00-HF01 — Hosted Android SDK preparation:** repair explicit SDK provisioning in both workflows; keep required JVM, lint, APK and CI24 gates. Observed M00 PR #1 CI failed before Gradle (SDK CLI missing); hosted acceptance remains pending on repaired head.

## M07A — Advanced App Links Manager
Merged as PR #2 at `3333be486b6d7d96030b79b7de3b246db8819406`; CI 46668488205 and CI24 46668488182 successful. Device acceptance pending; see [per-promise audit and operational boundaries](M07A-APP-LINKS.md).
Verify app-link surfaces; discover eligible installed handlers; persistent per-app Default/Always/Ask/Never/Manual-only; domain, domain+app, URL pattern policies; preferred alternative handlers; native confirmation dialog with remember once/app/domain/both; redirect protection; private browsing policies; temporary overrides and expiry; manual context-menu chooser; allow/deny lists; app signature binding; uninstalled handler and launch-failure browser fallback; link/intent inspector; rule simulator/conflicts/priorities/explanations; batch configuration and profiles; import/export/restore; sanitized history; emergency override; native settings. Test exact policy precedence, user gesture versus redirect, identity changes, restart, private restrictions, fallback and disable behavior.

## M01 — Advanced download management
B03 merged and hosted-qualified; [implementation, evidence and limitations](B03-DOWNLOADS-ROUTING.md). Device pending.
Native interception/chooser; external compatible downloader and XDM-XGO integration; authorized Termux handoff; per-site/MIME/extension rules; directory and filename validation; duplicate detection; queue; batch requests; scheduling/Wi-Fi/size restrictions; supported resume/retry/cancel; progress/errors/history; authentication safety and external failure fallback; W01 contract; settings. Test dispatch, missing handlers, transfer lifecycle, process death, server resume limits, no silent cookie/header disclosure and normal downloader preservation.

## M07B — General URL routing
B03 merged and hosted-qualified; [implementation, evidence and limitations](B03-DOWNLOADS-ROUTING.md). Device pending. Workspace dispatch is implemented in B05; authenticated W01 bridge remains unavailable.
Single native navigation interception; scheme/host/port/path/pattern matching; validated rewrites and tracking removal; external browsers/apps/downloads; private tabs; workspace contract; desktop mode; explicit blocking and confirmation; loop prevention; ordering/conflicts/profiles/backup/simulator; W01 integration. Preserve sensitive/signed URL bytes by default. Workspace dispatch is completed in M02; track dependency explicitly. Test competing rules, recursion, invalid URLs, unavailable destinations and exactly-once dispatch.

## W00 — Extension foundation and bridge feasibility
B04 merged and hosted-qualified, see [scope and verification](B04-WEBEXTENSION.md). Exact GeckoView 159 static API matrix; automatic bridge unavailable; explicit user-reviewed transport.
TypeScript project, exact Android API matrix and manifest selection; background/content lifecycles; responsive popup/options; feature switches; settings/migration; optional host permissions; tab/frame identity; typed messages; bridge feasibility, negotiation and authorization; standalone operation; build/lint/test; XPI packaging/signing workflow. Safe bridge absence is an explicit capability, not a working integration. Test permission denial, unsupported APIs, native absence, malformed and unauthorized messages. Activate Web CI with real locked sources and tests.

## W01 — Link collector and batch operations
B04 merged and hosted-qualified: standalone collection and batch download requests, M01 reviewed clipboard import and M07B simulator import; automatic native dispatch requires a verified bridge.
Accessible link/DOM/image/media discovery, relative URL resolution, deduplication, type/domain/URL filtering, search/sort, multi-selection, copy/export, inspector, standalone supported download actions, M01 batch and M07B routing handoff, frame/origin permissions. Test dynamically generated links, duplicate and invalid links, frame access and native absence. No hidden credential extraction.

## M02 — Advanced tabs and workspaces
B05 merged and hosted-qualified; [implementation, boundaries and device checklist](M02-WORKSPACES.md). Device acceptance pending.
Native tab-store identity; named workspaces/colored groups; automatic grouping; pin/protect; duplicate detection; search/sort; eligible suspension; snapshots/restoration; expiry; recently closed; bulk actions; private workspace access protection; M07B routing; import/export; native interface; persistence/process-death recovery. Test tab lifecycle, protection, restore, private separation, process death and workspace navigation. Do not claim genuine cookie isolation without verified Gecko contexts.

## M05 — Native appearance and gestures
B06 merged and hosted-qualified (PR #6 head `757b74a5f53f04083c6a1ae6ba8b439d3e600851`, merge `3ebbcb6d66cc68462af1ca5b0ea3ea6412158b55`, identical tree `83c5636bf19833d6dedc763730a4963febf4f619`, CI 46772682730 and CI24 46772682708). [Implementation and acceptance](B06-APPEARANCE.md). Device acceptance pending.
Exact UI hook discovery; toolbar position/height/density/colors/buttons/order; menu ordering/visibility; grid/list/compact tab tray; homepage shortcuts/layout; AMOLED/Material You/custom palettes; toolbar swipes/native gestures/long press; immersive mode; typography/scrolling; desktop-mode site rules; preview and reset. Test portrait/landscape, touch dispatch, accessibility, layout lifecycle and original behavior restoration.

## W02 — Webpage appearance and gestures
B06 merged and hosted-qualified (PR #6 head `757b74a5f53f04083c6a1ae6ba8b439d3e600851`, merge `3ebbcb6d66cc68462af1ca5b0ea3ea6412158b55`, identical tree `83c5636bf19833d6dedc763730a4963febf4f619`, CI 46772682730 and CI24 46772682708). [Implementation and acceptance](B06-APPEARANCE.md). Device acceptance pending.
Global and site CSS; editor/validation/preview; font scaling/families; color schemes/palettes; touch gestures/configurable actions; element/link inspection and contextual actions; site exceptions; import/export; optional native gesture coordination. Test forms, text selection, scroll, accessibility, permissions and gesture conflicts.

## M04 — Extension management
B07 merged and hosted-qualified (PR #7 head `d8fe123e311f3d63866f26d5a5475e6694d22437`, merge `78bd02f1f16bf02f9e9f87e60392d0b0c8738494`, identical tree `f2aa618848f990c5f16943f5d1d4abcca1e76586`, CI 46877168456 and CI24 46877168512). [Implementation, limitations and acceptance](B07-EXTENSIONS.md). Device acceptance pending.
Native controller integration; inventory/versions; enable/disable; named profiles/group activation; favorite shortcuts; permission inspection; supported private availability; list export; troubleshooting/quick disable; observable updates; dashboard; Web integration. Test failure paths and preserve native signatures and permission prompts.

## M06 — Native media integration
B08 merged; [implementation and acceptance](B08-MEDIA.md). CI24 passed; required CI and device acceptance unverified.
Native lifecycle/media sessions; installed player discovery/chooser and VLC/mpv dispatch; PiP; fullscreen orientation; supported background and audio-only operation; available format metadata; non-protected stream routing; diagnostics; W03 contract; settings. Test lifecycle, player absence, orientation, PiP and protected media refusal.

## W03 — Advanced webpage media toolkit
B08 merged; [implementation and acceptance](B08-MEDIA.md). CI24 passed; required CI and device acceptance unverified.
HTML/dynamic media discovery; multiple-player selection; speed/presets; position and resume; duration/metadata/format/resolution where observable; accessible media URL discovery/copy/share; supported audio-only/background; media and site preferences; M06 external dispatch and native state coordination; diagnostics. Test multiple elements, SPA lifecycle, cross-origin limits, blob/MSE/DRM unsupported handling, permission denial and standalone operation.

## M09 — Advanced Gecko configuration
B09 merged; required CI 46959886744 and CI24 46959886546 passed on PR #9 head 64f44c2242c060da22a08120bc2c3488514d5519; [implementation and acceptance](B09-GECKO-DIAGNOSTICS.md). Exact API support and limits documented; hosted/device acceptance pending.
Typed setting/capability/scope registry; font scale/color scheme; desktop viewport/user agent; supported inactive media and extension process settings; accessibility/zoom/scroll factor; explicit debugging; named profiles; import/export/reset; default/requested/effective values; invalid config recovery; visual editor. Exclude M03. Test effective values, unsupported scope, migration, rollback and global-vs-session distinctions.

## M10 — Performance and diagnostics
B09 merged; required CI 46959886744 and CI24 46959886546 passed on PR #9 head 64f44c2242c060da22a08120bc2c3488514d5519; [implementation and acceptance](B09-GECKO-DIAGNOSTICS.md). Stock-device baseline comparison pending.
Memory pressure; inactive-tab eligibility/protection; extension diagnostics; observable crashes; hook signature/capability status; routing/download/media diagnostics; sanitized logs; measured overhead; last-known-valid state; emergency recovery and feature-specific safe mode; browser-update reports; optional Web diagnostics. Measure against unmodified Iceraven; test failure/recovery and report limits honestly.

## M11 — Consolidated security and release
B10 source candidate; [consolidated audit and candidate acceptance](M11-SECURITY-RELEASE.md). No release/device qualification claimed.
Audit every promise; exact hooks and lifecycle; unsupported version and isolation; intent/application identity; private/credential and URL safety; extension permission/bridge security; migration/corruption/process death; portrait/landscape/accessibility; performance; Core-only/Web-only/combined; disable/uninstall; exact APK/XPI; required CI/CI24 reconciliation; actual device acceptance; signing/release checks; documentation and compatibility matrix. Independent source, package, native, hosted, device and release gates. No public release without separate authorization.

M00-HF02: correct API 37.0 SDK package identity in both required workflows and hosted verification; preserve full CI24 aggregation. Hosted/device acceptance remains pending.

M00-HF03: consolidated HookLab-based SDK package XML verification, explicit API 37.0 Gradle DSL and compatible hosted toolchain. Retain required CI/CI24 IDs and gates. Hosted/device acceptance pending.

M00-HF04: address Compose 1.13.0 AAR minimum compile SDK 37.1 in both required workflows, Gradle configuration and exact SDK verifier. Runtime API bounds and all hosted/device gates unchanged; acceptance pending.

## UX01 — Shared presentation foundation
Separate UX track: [design system, navigation, reusable primitives and reference adoption](UX01-SHARED-PRESENTATION.md). Actual device acceptance remains pending. Full browser-injected screens (UX02), companion screens (UX03) and WebExtension screens (UX08) are separate scope.

## UX02 — Native Iceraven settings entry and configuration integration
[Native entry, revision-bound configuration, fallback and acceptance](UX02-NATIVE-SETTINGS.md). UI injection is optional and does not change browser scope, APK admission or feature activation. Actual device/DEX runtime acceptance is independent.

## UX03 — Companion settings redesign
[Dashboard, navigation and diagnostics](UX03-COMPANION.md). PR #12 merged with required CI 47191660834 and CI24 47191660830 passed; physical acceptance pending.

## UX04 — Native workspace and extension management redesign
[Implementation, boundaries and acceptance](UX04-MANAGERS.md). Colored expandable workspace groups, bounded selection/action review, searchable extension cards, reviewed switches, profile chips and read-only permission detail. Hosted and physical acceptance are independent.

## UX05 — Media and contextual browser actions
See [UX05 design, integration and acceptance](UX05-MEDIA-CONTEXT.md). Hosted and physical acceptance remain separate.

## UX06 — App links, downloads and routing editors
[Policy editor, reviewed queue, native chooser and acceptance](UX06-ROUTING-DOWNLOADS.md). Hosted and physical acceptance are independent.

## UX07 — Appearance and Gecko visual editors
[Preview, scoped settings and acceptance](UX07-APPEARANCE-GECKO.md). Native appearance and Gecko settings redesign; WebExtension UI and device visual acceptance remain UX08 and UX09.

## UX08 — WebExtension presentation
[Workspace navigation, exact selection, reviewed media/appearance/settings and security boundaries](UX08-WEBEXTENSION.md). Physical and hosted acceptance remain separate.

## UX08-HF01 — Native accent integration
[Exact APK semantic gradient adapter, limits and device acceptance](UX08-HF01-ACCENT.md). Resolve the native loading-gradient coverage gap before UX09.

## UX09 — Physical UI and accessibility acceptance
Exercise the admitted Android/Gecko runtime and installed extension with portrait/landscape, text scaling, screen readers, navigation, permission/refusal/recovery, and native integration. Record exact device/build evidence; no release claim from local fixtures.
