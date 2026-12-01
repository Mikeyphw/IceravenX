# M02 — Advanced tabs and workspaces (B05)

Core 0.5.0. The unchanged optional WebExtension remains 0.4.0. Enable Advanced tabs and workspaces in IceravenX, restart or resume the admitted Iceraven browser, and open its stock tab tray. The Workspaces button appears on the matching, unlocked native tray. Use the in-browser panel to create, name and color groups, configure exact-host/subdomain auto-grouping and optional expiry, move, pin, search, sort, detect duplicates, select, close and suspend tabs. Disable the feature or safe mode to remove the hook lease and UI without deleting native tabs.

Regular membership is stored only in the target application's private no-backup storage, with bounded canonical versioned records and Android AtomicFile. Native tab ID plus creation timestamp is the key; no URL/position-based identity adoption. During native startup restore, membership is not pruned until restoreComplete. On malformed or unreadable data the feature refuses mutations and offers an explicit metadata-only reset from the unlocked regular tray. Pinned regular tabs are protected at the admitted BrowserStore's serialized dispatch boundary, including ordinary native single and bulk close actions. Deliberate nonrecoverable native purge and private-tab purge retain stock privacy behavior. Private workspaces are memory-only, accessible only with matching actual app/activity browsing mode, tray page and unlocked private screen, and cleared on pause, lock, disable or loss of private tabs. This is organizational grouping, not genuine Gecko cookie/context isolation.

Suspension and optional 24-hour-or-longer expiry are restricted to eligible, nonselected, unpinned normal tabs with query-free web URLs, and no loading, forms, media, PiP/fullscreen, prompts, pending or active downloads, permissions, window requests or initialization. Expiry is off by default, owner-configured per group, bounded to eight eligible tabs per foreground minute; there is no background service. Suspensions are native EngineAction requests; readback distinguishes actual engine absence, and stock selection owns engine restoration. Close requests skip busy/protected selections and report verified removals. Ordinary native single/bulk close protection is for regular pins; private purge and browser recovery are not overridden. Native private tabs remain stock-owned.

Snapshots store at most 64 eligible regular URL/pin pairs (16 snapshots total, no silent replacement at capacity), not credentials, forms, history stack or engine state. Restore only opens missing URL multiplicities in the same group; existing pinned requirements are applied to matching tabs, never automatically unpinning a current tab. A newly created tab's actual identity is recorded before dispatch; if native effects are uncertain stop, inspect live state, and do not automatically retry. Recently closed records capture only observed native removal of regular query-free URLs (32 records). Native recently-closed purge clears the module list; nonrecoverable purge does not create history. Export/import is explicit, versioned clipboard exchange of groups and snapshots only, with reviewed confirmation, strict bounds, duplicate/collision refusal, no live identities or private/recent history, no automatically opened URLs and new imported expiry disabled. Existing settings remain intact. The panel covers at most 512 managed memberships, with paged display and bounded selection; overflow is visible unassigned, never silently displaces existing pins.

M07B WORKSPACE routing now resolves a live named normal group after actual native restore completion and opens a new normal tab through the real add-tab use case, subject to existing routing restrictions (regular session, gesture/direct navigation, query-free HTTPS, no subframe or redirect). Missing group leaves original web navigation native. Creation binds native identity before dispatch. A store/identity/URL-bound one-shot lease suppresses recursion only for the newly created tab, not other tabs; uncertain native outcome does not replay original navigation. The simulator previews policy only: actual group existence/availability is checked in Iceraven. W01 reviewed route simulation remains unchanged. No new exported IPC or native bridge.

## Promise map
| ID | Implementation and local evidence |
|---|---|
| M02.01 | Exact APK store/tab actions and native ID+creation binding; identity and incomplete-restore tests |
| M02.02 | Named workspaces, color and group edit/delete; group validation and removal tests |
| M02.03 | Host-bound automatic grouping; precedence and manual/pinned override tests |
| M02.04 | Regular native pin protection and bounded bulk admission; pin and busy tests |
| M02.05 | Exact normalized URL duplicate detection including query/fragment; duplicate tests |
| M02.06 | Search, sort, bounded selection and native panel; search and pin-first tests |
| M02.07 | Eligible native suspension with active transfer and lifecycle checks; busy/selected/private tests |
| M02.08 | Bounded regular snapshots and idempotent missing-URL restoration; safe snapshot and capacity tests |
| M02.09 | Opt-in foreground expiry, no selected/protected/busy/private eviction; expiry tests |
| M02.10 | Observed normal tab closure history and reopen, purge handling; disappearance test |
| M02.11 | Native select/close/suspend and group/pin batch operations; exact action and admission tests |
| M02.12 | Actual private mode/page/lock checks and ephemeral state; private separation tests |
| M02.13 | M07B actual named-workspace dispatch, missing group fallback and one-shot lease; route and lease tests |
| M02.14 | Explicit regular-only import/export, collision and migration refusal; codec and import tests |
| M02.15 | Native unlocked tab tray button and panel, config schema and separate lease; profile and migration tests |
| M02.16 | Native restore-complete, atomic metadata and explicit reset, persistence and native identity tests |

## Device acceptance (independent)
On the exact admitted APK, verify enable/disable/reload, tray UI and accessibility in normal/private locked/unlocked modes, pin and native close behavior including clear-private and deliberate nonrecoverable purge, auto grouping and actual native tab identity through restart, form/media/download protection and suspend/restore, foreground expiry, snapshots/reopen after process death and corrupt-state recovery, import refusal, workspace route creation and loop prevention, and original M07A/B03 routing when unavailable. Repeat normal/private switching and orientation changes. Static target discovery and local JVM policy tests do not prove these ART/UI/runtime outcomes. No cookie isolation or release acceptance is claimed.
