# M07A — Advanced App Links Manager (0.2.0)

## Usage and scope
Enable the independent Advanced App Links feature in the companion and disable safe mode intentionally. Select a profile, inspect a representative HTTP(S) URL to discover current eligible non-browser handlers, select one or more applications, and save app/domain/pattern rules. Global Default delegates eligible unrestricted normal navigation to stock Iceraven. Always attempts one current eligible component on a foreground trusted gesture; multiple candidates/off-main dispatch require confirmation. Ask leaves navigation in the browser and offers a chooser. Never keeps the managed link in the browser; Manual-only requires the stock explicit open-link/page-menu action. Automatic redirects are blocked by default; allowing redirects still requires a gesture and a prompt. Private defaults to Block, with optional Ask (once only). Emergency blocks managed web launches. Disabling APP_LINKS or safe mode restores native behavior. Rule scopes are evaluated by temporary expiry > URL pattern > domain+app > app > domain > global, then priority, longest path/domain, stable rule ID. Allow/deny, private, gesture and session admission are applied independently; deny list wins. Conflicts are highlighted. A chosen alternative must still handle the original URL and match its current signing set. Ambiguous encoded separators, dot segments, unsupported schemes, userinfo and invalid URLs are excluded from managed automatic dispatch.

Stock long-press and page-menu actions are integrated where they exist; no new long-press menu entry is injected when native Iceraven hides it. A missing/uninstalled handler keeps navigation in the browser; no marketplace redirect is synthesized. Custom schemes, native authentication and wallet handling are not rewritten by M07A; regular private web navigation is always protected. General scheme/intent routing belongs to M07B. A normal external/custom session retains native behavior to avoid breaking authentication. Unknown session admission refuses managed launches. Confirmations are foreground-only, bound to the current config and selected tab, expire after 60 seconds, and consume their authorization once. The original URL is delivered to the selected app without extras, cookies, referrers, or headers. The inspector exposes the URL the owner enters and exact current eligible components, not privileged arbitrary intent payloads. Remembering app/domain/both requires a successful explicit confirmation and revision-bound provider write; no private remembering. History stores only bounded timestamp/action/reason records. Backup/import concerns settings only; imported or restored rules start in safe mode.

## Static target evidence
Exact APK digest and source revision are in config/compatibility/iceraven-2.52.0-arm64.json. Upstream Fenix source revision bf611e46c81a823e04671ab8237a4939023d0fb9 and Android Components 5d1ba5a731796253beb47ec7c6e0060420974c6d. Actual DEX defines the interceptor, the synthetic long-press callback, context-menu start and page-menu event; source-level handleAppIntent is inlined, not a hook. `tools/inspect_apk.py` verifies 7 active methods, 4 remaining candidates, 11 accessor methods and 9 fields on the 40,755-class supplied APK. The whole APK digest is an additional admission prerequisite; static evidence is not actual hooking on ART.

## Promise audit
All rows are source-implemented within the stated scope; the named cases run in the same actual FoundationCases suite and hosted JUnit roster. Android-specific execution is pending hosted/device qualification. Do not infer device acceptance from this table.

| ID | Implementation and verification |
|---|---|
| M07A.01 | Compatibility.kt, LinkSurfaces, ModuleEntry atomic group; exact DEX methods/fields/accessors |
| M07A.02 | AndroidLinkHandlers: exact BROWSABLE resolver, exported enabled permission-free and non-browser filtering; actual device discovery pending |
| M07A.03 | AppLinksPolicy modes; links_global_* and links_manual_* |
| M07A.04 | Domain and subdomain segment boundaries; links_pattern_domain_boundary |
| M07A.05 | App+domain precedence; links_domain_app_over_app |
| M07A.06 | Scheme/port/path pattern; links_pattern_*, links_scheme_port_match, links_path_ambiguity |
| M07A.07 | Current signer-bound alternatives; links_alternative_* |
| M07A.08 | Native chooser, details, explicit final confirmation; LinkPromptGate lease cases; UI device pending |
| M07A.09 | Remember app/domain/both, revision-bound provider; links_remember_* |
| M07A.10 | Gesture, subframe, redirect and loop safeguards; links_redirect_*, links_gesture_required, links_subframe |
| M07A.11 | Independent Block/Ask, no private remember/history; links_private_* |
| M07A.12 | Temporary override priority and expiration; links_temporary_* |
| M07A.13 | Actual stock long-press callback and page action; links_manual_*; device pending |
| M07A.14 | Signer-aware allow/deny and deny precedence; links_allowlist_identity, links_denylist_* |
| M07A.15 | Current signer identity on discovery and before launch; links_signer_change, links_bad_signer |
| M07A.16 | Missing or changed handler stays in browser, exceptions no stock relaunch; links_missing_handler, links_alternative_uninstalled |
| M07A.17 | Companion URL/handler inspector, chosen app details; Android UI pending |
| M07A.18 | Same policy used by simulator and runtime, conflict detector; links_tie_deterministic_and_conflict |
| M07A.19 | Deterministic rule IDs, specificity, priority and reason; links_priority, links_pattern_over_domain_app |
| M07A.20 | Batch checked apps, named profiles; links_backup_roundtrip |
| M07A.21 | Bounded canonical config export, import and previous restore; links_backup_*, links_atomic_config_roundtrip |
| M07A.22 | Sanitized bounded history via exact caller provider; private events excluded; Android IPC pending |
| M07A.23 | Emergency override including manual; links_emergency_even_manual |
| M07A.24 | Independent Material 3 companion editor, selection, profiles, simulator, history, safe mode; UI pending |
| M07A.25 | Config revision, original schema migration and hook isolation; links_migrate_prior_schema_disabled, links_registry_* |
| M07A.26 | Actual local Kotlin/Python regression, exact APK verification, required hosted tests preserved; device checklist below |

## Device acceptance (not performed by local source qualification)
On exact supplied APK and compatible modern LSPosed: activate only Iceraven; verify ACTIVE status independently; exercise each mode with a real installed handler, alternative and removal/reinstall; check same-domain clicks, automatic redirect, background/subframe, private block and prompt; use native long-press and page-menu chooser; check canceled and stale/repeated dialogs, failed launch and normal browser fallback. Verify remembered rules actually persist across process restarts, revision conflicts refuse, backup/import safe-mode recovery, expired rules, signer changes and allow/deny. Switch off APP_LINKS and verify unmodified navigation/manual menu; safe mode leaves other probes isolated, unsupported APK never activates. Inspect provider history and settings for no private/raw URL data. Verify rotation, activity pause, prompt accessibility, low-memory and process death. Device and release acceptance remain independent.
