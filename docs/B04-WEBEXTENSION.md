# B04 — W00/W01 (0.4.0)

## Use
Install a signed XPI through Iceraven's supported add-on installation path; the locally built/CI XPI is unsigned and is not guaranteed installable. In the add-on popup press Collect / refresh on the current regular HTTP(S) tab. It takes a fresh bounded DOM snapshot: anchors/areas, images, responsive image selection, audio/video and source elements, posters, and accessible open shadow roots. No network sniffing, hidden credentials, cookies, form values, background browsing collection or automatic URL transmission. Closed shadow roots, restricted browser pages and ungranted cross-origin frames are unavailable. The first appearance of a URL determines its type and label. Filter by kind, domain boundary and search text; sort; select filtered entries, inspect origin/frame ID, copy plain URLs or JSON, or request JSON file saving. Explicit export may include query tokens: review before sharing. The collector is disabled in private browsing.

Options persist only settings, support schema migration and reset/revoke; collection is disabled on corrupt/unknown settings. Frames default off. To collect subframes enable frames, grant optional frame identity lookup (`webNavigation`) and exact host permissions individually. Frame injection uses browser-provided frame ID plus document ID/URL readback and current permission; inaccessible or changed frames are excluded. Top-only collection binds active tab ID and URL before and after capture; without frame permission it cannot prove document UUID across same-URL reloads. Results are in memory and expire; refreshing discards the selection. DOM changes are collected only on explicit refresh, not continuously.

## Native handoff and standalone downloads
Enable browser download requests in options. The popup requests optional downloads permission only on explicit action. Up to 32 selected query-free HTTPS URLs are sent using browser `downloads.download`; browser owns the transfer. No copied cookies, headers or referrers, no automatic retry. A browser request ID means REQUESTED, not completed. An exception means UNKNOWN and is never automatically retried; recollect only after checking browser state. Nonpersistent background restarts lose in-memory snapshots and attempt history, so do not repeat an uncertain request without checking. Android GeckoView's adapter rejects search, pause, resume, cancel, open and erase; the extension does not expose fictitious controls. The embedder may reject download requests or file-saving; JSON text and native owner-reviewed M01 handoff remain available.

**Native batch:** select 1–32 eligible URLs, Copy native batch, open IceravenX companion → Downloads & URL routing → Managed downloads → Import W01 batch. Verify URLs, choose directory, limits, Wi-Fi and delay, then explicitly Queue batch (Downloads feature must be enabled). The untrusted clipboard envelope `ICX-W01/1 batch` + newline-separated URLs is bounded at 32,000 chars; native parser validates exact version, kind, count, uniqueness and the existing PublicTransfer policy. No queue mutation occurs on import. Existing B03 queue owns persistence, duplicate prevention and transfer execution.

**Native route:** select one eligible URL, Copy native route, companion → Downloads & URL routing → Rule simulator → Import W01 route, then Simulate. It uses actual native M07B policy, no automatic route mutation or launch. The collector also offers a direct user-click browser link; ordinary native browsing policy applies according to actual browser admission. Automatic execution of M07B decisions on behalf of the extension is unavailable without authenticated browser context; do not claim the simulator performs navigation. The clipboard is user-mediated, not authenticated extension identity. No exported provider, service or native messaging delegate is added. All native security boundaries from M07A/B03 remain unchanged.

## Exact target feasibility
`python3 -B tools/inspect_web_api.py ORIGINAL.apk` matches the exact admitted Iceraven 2.52.0 digest and the `assets/omni.ja` member digests in `config/compatibility/web-api-iceraven-2.52.0.json`. GeckoView AppConstants is 159.0, Android tabs schema admits `executeScript` only through MV2, and built-in manifests use MV2. Manifest chooses MV2 event page, activeTab/storage, optional exact HTTP(S) origin grants, downloads and webNavigation. Private access not allowed. `GeckoViewWebExtension.sys.mjs` routes native messages through an embedding-app dispatcher with extension ID and nativeApp, and built-in extensions have special native messaging declarations. No evidence of an authenticated delegate for this new ordinary add-on identity exists; negotiation returns `EMBEDDER_DELEGATE_UNVERIFIED` and never attempts privileged native messaging. Runtime API presence, embedder consent, real installability, browser behavior and actual bridge support must be verified independently. Static API presence is not a runtime success claim.

## Promise map
| ID | Implementation / evidence |
|---|---|
| W00.01 | TypeScript strict project, exact lock, deterministic XPI builder |
| W00.02 | APK/omni API matrix and MV2 choice, `inspect_web_api.py` |
| W00.03 | Nonpersistent background, explicit content injection and ephemeral snapshots |
| W00.04 | Responsive popup/options and accessible controls |
| W00.05 | Feature switches, versioned settings migration, corrupt-state fail closed |
| W00.06 | Optional permission grants/revocation; explicit frame permission |
| W00.07 | Tab/URL, browser frame/document identity and readback; typed sender/request validation |
| W00.08 | Static bridge feasibility; unavailable capability and protocol refusal, no untrusted endpoint |
| W00.09 | Standalone operation, no private or automatic browsing capture |
| W00.10 | Locked Web CI, CI24 exact roster and artifact checks; unsigned XPI |
| W00.11 | Owner-authorized unlisted AMO signing workflow, payload readback, device trust pending |
| W01.01 | Actual DOM collector and dynamic refresh, media/image source discovery |
| W01.02 | URL resolution, bounded validation and deduplication |
| W01.03 | Type/domain/search/sort filters, selection and inspection |
| W01.04 | Explicit copy/export JSON and browser-owned file save |
| W01.05 | Optional browser download requests, bounded selection, no blind retry |
| W01.06 | M01 explicit import → review → existing BatchTransferRequest and real queue |
| W01.07 | M07B explicit route import → real simulator; ordinary browser link; automatic native dispatch unavailable |
| W01.08 | Frame/origin permission, private and malformed message refusal; no secret extraction |

## Qualification and acceptance
`npm ci && npm run lint && npm test && npm run build` in extension (Node 22, TypeScript 5.8.3). The independent CI24 job also emits exact results and XPI receipts. `python3 -B -m unittest discover -s tests -t .` and existing pure Kotlin foundation cases include strict W01 parser tests. Android Gradle remains hosted-only. Sign only from approved main SHA after hosted success using explicit workflow; configure protected AMO signing environment first. No AMO credentials or signing calls are part of normal PRs. Owner checks on the exact browser/device: install signed extension, collect dynamic page and inaccessible iframe, revoke permission, test private refusal, query link export warning, download request and denial, companion batch confirmation and duplicate rejection, route import and simulated decision, configuration restart, and previous M07A/B03 behavior. Actual browser UI and native device acceptance pending.
