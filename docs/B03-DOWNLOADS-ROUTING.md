# B03 — Advanced downloads (M01) and General URL routing (M07B)

Candidate 0.3.0; source baseline M07A merge `3333be486b6d7d96030b79b7de3b246db8819406`, tree `747dadab575dfea3683dd6868a354430501395c4`. M07A's hosted CI/CI24 are already green; B03's hosted build and real-device acceptance are separate. Only the exact admitted Iceraven 2.52.0 APK can activate these hooks. No additional hook target package or runtime is introduced.

## Use

Enable Advanced downloads and/or General URL routing independently in the companion and leave safe mode explicitly. Define a profile and a rule; the simulator reports the winning action and reason. Higher priorities win, followed by selector specificity and path length, with conflicting equal-ranked policies refusing managed dispatch. Unmatched, external-session, private-session and opaque download requests remain native. App Links denies/emergency still apply to external navigation. The single shared native interception lease preserves the existing App Links feature when URL routing is disabled.

For downloads, a matching public HTTPS request with no browser-owned response can show a native chooser: original Iceraven, managed queue or admitted external downloader (as configured). The external resolver uses exact ACTION_VIEW + MIME and BROWSABLE component identity and current signer; XDM-XGO's release/debug/devunsigned package variants use its exported downloader activity contract. Missing/changed handler or explicit admission refusal falls back to the original downloader; uncertain durable admission does not blindly create another transfer. User choice is mandatory before transfer away from browser ownership. Query strings/fragments, opaque/blob URLs, private/external sessions, browser-owned responses and ambiguous paths never enter the managed queue. A URL without a query is not proof of public access: managed GETs carry no browser cookies/referrer/authorization; servers that require them remain browser work. No silent cookie or header extraction is implemented.

For managed transfers, directory names are relative logical subdirectories under the companion's private storage, never arbitrary filesystem paths. Use Android's document picker to export a completed file to Downloads or another permitted destination; export checks its committed SHA-256. Add batches of at most 32 unique public HTTPS URLs. JobScheduler owns deferred work, network constraints and process-restart scheduling; Wi-Fi is also checked on the selected network, not just the unmetered flag. Queue records persist phase, checkpoint, total, validator, attempts, error and final digest. Strong ETag and exact Content-Range permit append; ignored range/416 safely restart; invalid ranges/validator mismatch fail without accepting bad bytes. Retry from start discards the partial. Cancellation never deletes a completed file; completed deletion requires explicit confirmation. A bounded queue and duplicate checks prevent repeat admission. Scheduling refusal leaves the queue retained; Reconcile/schedule retries OS admission. No assertion of exact alarm timing or uninterrupted execution across force-stop is made.

Termux handoff requires installed pinned signer, the exported RUN_COMMAND service with its actual permission, user authorization and Termux allow-external-apps. It uses a fixed curl executable and explicit argument vector, not shell evaluation. curl configuration globbing is disabled, protocols and redirects are HTTPS only, and output is a unique prefixed file in Termux home. The review activity requires a short-lived, single-use ticket from the admitted browser and revalidates the rule. Service dispatch is not transfer completion; users can return to the original URL if execution fails. Termux and other external apps own their own transfer state.

Navigation matches exact scheme/host/port and segment-prefix patterns (optional subdomains). Select browser, block, exact HTTPS replacement, conservative known-tracking-only removal, signer-bound external handler, managed download, new private tab or desktop mode. Sensitive query-bearing URLs are not rewritten or exported; tracking removal refuses unknown parameter names. External actions require foreground confirmation; raw `intent:` is never parsed into an arbitrary Intent. A rule may explicitly block it or leave native handling unchanged. External handlers must be visible through Android package visibility and an exact BROWSABLE resolver; otherwise native fallback is retained. Workspace destination reports M02_REQUIRED when M02 is unavailable; B05 enables actual named native workspace dispatch (see M02-WORKSPACES.md). Rewrite loop/chain refusal and short-lived one-shot bypass avoid recursive ownership. Private-session navigation stays under native/M07A restrictions; a private-tab route from an admitted normal session explicitly opens a private tab.

## Cross-milestone contracts

`BatchTransferRequest(version=1, requestId, urls, directory, maxBytes, wifiOnly, delayMinutes)` is the bounded W01 native value contract; it derives stable per-item identities and is used by the companion's batch form. The queue owns `TransferSpec` admission, and `NavigationRequest`/`NavigationDecision` define the native routing simulation contract. W00/W01 must establish authenticated origin/frame/request binding, capability negotiation and user-visible consent before a bridge may call them. No extension listener, unauthenticated external provider or claim of working WebExtension integration is introduced in B03. B05 implements actual workspace ownership and dispatch when admitted. Neither retired M03 nor M08 is reintroduced.

## Per-promise source and qualification map

JVM `b03_*` tests are shared with the hosted JUnit roster; Python contracts check source invariants and APK inspection verifies actual DEX signatures, flags and offsets. Android execution, installed downloader integration and JobScheduler process-death behavior must still be exercised on the target device.

| Promise | Implementation / evidence |
|---|---|
| M01.01 | `B03Surfaces`, exact DownloadsFeature void callback and consume/cancel; static APK roster; device chooser pending |
| M01.02 | `ExternalRoutes`, exact signer/component resolution and recheck; source regression, installed-handler acceptance pending |
| M01.03 | XDM-XGO package variants and ACTION_VIEW+BROWSABLE MIME contract; `b03_download_xdm_variants`; device integration pending |
| M01.04 | `TermuxTickets`, review and fixed argv; `test_termux_explicit_ticket`; installed Termux/curl execution pending |
| M01.05 | Scheme/site, MIME and extension policy; `b03_download_policy`, selector tests |
| M01.06 | Relative directory/filename checks; `b03_filename_directory`; SAF export pending device |
| M01.07 | Stable IDs and duplicate keys; `b03_download_duplicate`, queue admission source checks |
| M01.08 | Durable queue + JobScheduler; `b03_transfer_state`; Android scheduling pending |
| M01.09 | Atomic batch admission and bounded W01 values; `b03_batch_contract` |
| M01.10 | Earliest time and selected-network Wi-Fi gate; `b03_batch_contract`, constraint checks; device scheduling pending |
| M01.11 | Known size admission and actual streaming limit; `b03_download_size`, `b03_transfer_limit` |
| M01.12 | Strong ETag range validation, safe restart and retry; `b03_transfer_resume`, bad-range, 416 and ignored-range cases |
| M01.13 | Pause/cancel/retry transitions and no completed overwrite; transfer state/cancel tests, real process death pending |
| M01.14 | Durable checkpoints, reason codes, status, final digest and history; transfer full/truncation tests; device UI pending |
| M01.15 | Browser-owned response/private/query refusal and no copied browser headers; `b03_download_private`, transfer full and redirect tests |
| M01.16 | Explicit native choice/missing-handler/refused admission; uncertain admission retains ownership; source checks, device fallback pending |
| M01.17 | Bounded batch and settings/backup/simulator; profile/migration/batch tests; W01 bridge deferred |
| M07B.01 | Single shared App Links/navigation hook with independent leases; source contract |
| M07B.02 | Scheme/host/port/segment-prefix, subdomain and custom scheme matching; `b03_selector_*`, custom scheme tests |
| M07B.03 | Validated exact rewrite and loop/chain refusal; `b03_route_rewrite*`, HTTP upgrade case |
| M07B.04 | Tracking-only removal, unknown parameters unchanged; `b03_route_tracking` |
| M07B.05 | Signer-bound external app/browser routing, confirmation and M07A restrictions; source checks, emergency case; device dispatch pending |
| M07B.06 | Managed-download route goes through same provider/queue and checks download policy; provider constraints regression |
| M07B.07 | New private tab exact optimized native accessor, existing private session restrictions; static APK and private-preservation case; device pending |
| M07B.08 | Workspace requires M02; B05 actual dispatch, `b03_route_workspace` and `m02_route_admitted` |
| M07B.09 | Exact engine desktop-mode method plus one-shot reload; APK inspection; device acceptance pending |
| M07B.10 | Explicit block, browser and confirmation decisions; block/browser/gesture/confirmation tests |
| M07B.11 | One-shot route tokens and bounded in-flight dispatch, rewrite chain refusal; source checks and loop test; device repeated callbacks pending |
| M07B.12 | Priorities/conflicts/profiles/backup; `b03_route_priority_conflict`, profile roundtrip |
| M07B.13 | Simulator and independent activation/migration; registry isolation and migration cases |
| M07B.14 | W01 value/decision contracts; no bridge claim; batch contract |

## Device acceptance checklist (not yet executed)

1. Activate exact supported Iceraven with M07A retained. Turn B03 on/off independently; ensure default browser/app-links behavior is unchanged when disabled, and safe mode is effective.
2. Use an owner-controlled HTTPS download endpoint serving a known file, strong ETag, Range and a deliberately truncated body. Test chooser original/cancel, managed admission, duplicate clicks, size guard, pause/resume, Retry from start, forced process termination/restart, network loss/metered Wi-Fi, schedule delay, export digest and completed deletion. Confirm unauthorized/private/query/response paths stay native. Test installed XDM and Termux including signer change/missing service/denied permission and explicit fallback. No invented success from dispatch.
3. Test matching/nonmatching host, subdomain, port and path, conflicts, block/confirm cancellation, exact rewrite loop, tracking and signed URLs, private-tab creation, desktop, external handler removal and repeated clicks. Confirm no second external launch and M07A denies/emergency preserved. Test actual workspace dispatch with M02 enabled, and native fallback when disabled or missing.

The retained SDK and native callback ABI are admitted statically against DEX; only hosted Android compilation and actual LSPosed/device execution can settle the remaining runtime gates.
