# B07 — M04 Extension management

Source candidate 0.7.0, exact Iceraven 2.52.0 arm64 profile only. In the Material 3 companion, enable Extension management, restart Iceraven if necessary, enter normal browsing mode, open Add-ons and select **IceravenX extension dashboard** in the stock toolbar overflow. The dashboard is an accessible browser-context Android dialog, not a claim of a separate Compose UI inside Fenix. Stock Add-ons, signing, installation and permission prompts remain authoritative.

## Operations and boundaries

| Promise | Production route / limit |
|---|---|
| Inventory, versions and activation | Fresh Gecko controller list and metadata; no catalog/network scraping; unavailable inventory refuses changes. |
| Enable/disable | Native Gecko user source, exact fresh state and installed cache + browser-store + stock adapter agreement; refuses built-in, temporary, blocked or non-user disable flags for enabling. No automatic signature or permission bypass. |
| Named profiles and group activation | Explicit desired-state set bound to IDs, versions and reported signing state (not a certificate fingerprint). Every changed entry is reviewed and executed serially. New/missing/changed entries refuse stale plans. A failed or uncertain batch stops; already verified operations remain. No automatic rollback or replay. |
| Favorites | Persistent favorite IDs, favorites filter, search, pagination and direct native details shortcut. |
| Permission inspection | Required API/origin/data permissions, requested and granted optional lists from live metadata, signing/disable/blocklist status. Missing values are reported as unavailable, never falsely granted. |
| Private availability | Stock details navigation only in unlocked normal browsing; the native private switch and eligibility/permission flow retain authority. No profiles can grant private access. |
| Updates | Observes version and native update-date changes on live refresh across dashboard visits in the same process. No automatic update check/install, no unsupported available-version promise. |
| Export/import | Explicit clipboard inventory and canonical bounded versioned profiles/favorites, atomic browser-private file. Import only replaces metadata after confirmation and never executes operations. No URL/session history/permission origins in exports. Corrupt storage is retained and edits refuse. |
| Troubleshooting | Save baseline, disable one or all manageable user extensions with review; restore by reviewing a profile. No hidden changes or auto-replay. Timeouts/unknown native effects block further managed operations until browser restart. |
| Web integration | Own WebExtension granted APIs/origins via permissions.getAll, existing own grant/revoke UI, and instructions for native dashboard. No management permission or automatic bridge (W00 constraint). |

The hook is admitted only for the exact APK and declared lifecycle/method/field roster; other versions retain stock behavior. Lifecycle checks refuse stale screens, private/locked state, pending native prompts/actions and disabled extension processes. Updates to filtered native lists do not insert unrelated hidden rows. The dashboard never installs/uninstalls extensions, edits Gecko profile files or intercepts signature/permission checks. Diagnostics contain reason codes, not extension IDs or permission origin values. The reported signing state is an observation, not proof of publisher identity.

## Device acceptance (pending)

1. Verify exact target APK and LSPosed activation; compare stock add-ons with feature disabled and enabled. Test unsupported APK refusal, private lock, rotation, screen close, background, restart and module disable.
2. With two disposable signed test extensions and a built-in add-on, compare inventory, versions and permission categories with Gecko/stock settings; verify built-in controls refuse. Toggle a user extension, verify actual behavior and native Add-ons list after search/filter and reentry. Test non-user-disabled or blocklisted extension refusal.
3. Save/edit/import a profile, review and activate it, verify each state in stock UI; simulate version changes, missing extension, native permission prompt, partial failures, callback loss, process death and recovery. Ensure no replay or privilege escalation.
4. Use native details to test an eligible private setting and a prohibited one. Check private lock and permission prompts remain stock; no private state in profile backup.
5. Observe a real update after refresh; verify permission inspection and update label. Save baseline, isolate a conflict, restore explicitly. Export and review inventory/profile fields; reject corrupt/oversized backups.
6. Test optional WebExtension permissions and revoked host access, no automatic bridge or cross-extension permission access. Check both components separately and together, accessibility and normal navigation.

Hosted required CI/CI24, Android build/lint, real device and signed release acceptance remain separate gates.
