# B08 — M06 native media and W03 webpage toolkit

## Native

Enable **Native media dashboard** in the companion and restart the admitted browser process. In a regular foreground browser fragment, a Media button is shown only when the selected tab has an observable media session. The dashboard exposes the current playback state, supported play/pause/stop/track/seek requests, duration, position, rate, dimensions and track counts. Requests are rechecked against the exact live tab/controller/source generation. A request is not confirmation of completed playback. Private tabs, external sessions, recording, permission prompts, forms, loading, unsupported surfaces and incompatible APKs fail closed.

PiP uses the stock browser's onHomePressed feature path for a playing fullscreen video when the platform supports it. Fullscreen orientation is an explicit temporary lease; it is restored on lifecycle exit or loss of ownership, without overriding a later different orientation. Unsupported platform/multi-window conditions are refused. Background playback and audio focus remain entirely browser-owned; an audio-only session is identified when observable. No forced background playback, audio focus bypass, synthetic media session or unsupported native format claim is made.

In companion Media settings, paste the W03 handoff, explicitly attest that the direct HTTPS candidate is public and unprotected, then discover eligible installed players. VLC/mpv are prioritized when present. Review the exact component and URL; the app identity and component are rechecked at launch. No browser cookies, authorization headers or hidden sources are transferred. The browser's native metadata alone cannot attest protection status, so there is no automatic native stream export. Diagnostics contain bounded event codes, not page URLs, titles or positions.

## WebExtension

The independent popup's Media toolkit uses an explicit active-tab scan, bounded to 64 media elements and open shadow roots in the accessible top document. Select a player to inspect observable metadata, play/pause, set one of the speed presets or seek within reported seekable ranges. Rescan after navigation, source replacement or revoked access. Cross-origin frames, closed shadow roots and inaccessible pages are not scanned. The panel reports limited coverage rather than inventing players.

Save a speed per exact site origin and apply it explicitly. Save and resume a reviewed position for an exact direct media URL, not an opaque stream. Preferences can be disabled/reset in Options; no private browsing or silent history capture is enabled. The browser controls autoplay, background and media permissions. Video track deselection is offered only when a compatible track API is exposed; its temporary lease is released on source change, hide, page exit, revocation or explicit restore. Unsupported track APIs do not emulate audio-only mode.

Copy/share a reviewed direct HTTPS file candidate or copy the `ICX-W03/1` newline-delimited native handoff for manual companion import. The candidate is limited to an allowlisted file suffix, query/fragment-free URL and non-local-looking host; observed encryption, media keys, stream objects, blob/MSE sources, unknown protection state, credential-like URL syntax and opaque sources are refused. This is not a DRM attestation or a guarantee of public DNS/content. Review before exporting; no network probing, manifest extraction or automatic native bridge is performed. The browser's standard controls remain in charge.

## Qualification boundaries

The admitted APK profile pins actual DEX methods/fields, including the R8-surviving PiP entry point. Local foundation and isolated DOM tests exercise behavior and refusal paths; Android build/lint and physical device operation are independent hosted/device gates. Unsigned XPI is not release signing. Existing B01–B07 behavior, workflows and retired feature exclusions are preserved.
