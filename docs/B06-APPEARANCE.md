# B06 — Native appearance and webpage gestures (0.6.0)

## Native configuration
Enable **Native appearance and gestures** in the IceravenX companion, configure the appearance card, and restart the admitted Iceraven process. The native overrides are bound to the startup configuration so that a live settings edit cannot create a half-rebuilt Compose layout. The stock selections preserve native preference values; resetting restores module defaults. Disable the feature or enable safe mode to remove its hooks; restart the browser to rebuild already-composed UI. No Fenix preference writes are made.

| Requirement | Source implementation / boundary |
|---|---|
| Exact UI discovery | Exact admitted APK digest and profile; 33 appearance hook targets (including optional immersive callbacks), 7 extra accessors, 60 fields; not a proof of live callback execution. |
| Toolbar position / height / density | Stock/top/bottom, stock/simple/expanded; address bar height increments 0–16 dp on two exact DEX call sites, matching native height compensation. Never shrink below native touch sizes. |
| Colors / buttons / order | Material You (API 31+) or contrast-adjusted custom primary accent and paired foregrounds in native light/dark color schemes; retain stock surface/security colors and private palette. Native shortcut slots and ordering of recognized actions within their native slots. No fabricated or reparented Compose views. |
| Menu order / visibility | Recognized optional actions within seven exact stock browser sections; retain security, settings, unknown and private/custom menu controls. |
| Grid / list / compact | Native grid preference; compact grid adjusts card aspect ratio to at least 1:1. |
| Homepage | Toggle existing shortcuts, recent tabs and bookmarks sections. Native ordering and layout constraints remain authoritative. |
| Themes | Stock, system, light, dark and OLED; suppress auto-battery theme only for an explicit override. |
| Native gestures / long press | Disable dynamic toolbar, toolbar tab swipe, pull-to-refresh, vertical tray swipe or normal tab-counter long press. Never force-enable ineligible gestures or change private tab-counter actions. |
| Immersive | API 30+ only, normal foreground browser fragment with known regular nonbusy selected tab, no native fullscreen, keyboard, private lock or touch exploration; system bars revealed by swipe. Owns only its acquired bar lease, releases on focus loss, fragment departure, native fullscreen, app-store private/tray state changes or disable. |
| Typography / scrolling | Native font preference scale 75–200% or stock, dynamic toolbar setting. |
| Desktop site rules | Existing M07B site routing desktop-mode rule and its original native admission; no second conflicting implementation. |
| Preview / reset | Requested preferences, contrast preview, explicit reset in companion. Preview is not a rendered browser screenshot. |

## Webpage appearance
Open the extension's options, enable Appearance, choose global style or an exact HTTP(S) origin override, and save. An exception disables the global style on that origin. Preview the validated stylesheet on a local packaged document; import/export uses bounded versioned JSON. The CSS editor deliberately supports only appearance declarations and simple selectors, not arbitrary executable CSS, network URLs, arbitrary selectors, or concealment/layout tricks. Built-in light, dark, OLED, sepia and custom colors affect document text/background and do not promise a complete transformation of every site element. Font families and root font scale use CSS.

Use the popup to apply, remove, or inspect a regular active web tab. Optional automatic application requires explicit host permission and the target browser's storage change and permission revocation events; no private browsing or subframe injection. The page code checks the actual URL before applying or operating. On same-origin SPA navigation, styles remain origin-scoped but actions bound to the old URL refuse until reapplied. The page removes its owned style/handle/listeners on removal, configuration/revocation changes or page lifecycle exit.

Enable gestures to use the isolated, opt-in page handle: choose back, forward, top, bottom, inspect or none for each direction; equivalent buttons avoid requiring touch gestures. Do not intercept general page touch or scroll. Editing, text selection, multitouch, canceled or stale gestures are refused. The inspector displays element/link details as text and supports explicit contextual actions. M05 native controls remain separate: disable native gestures if desired, or use the webpage handle without competing for the browser toolbar gesture surface. No automatic cross-process native gesture coordination or privileged bridge is claimed.

## Acceptance
Source tests exercise policy, configuration migration and compiled webpage code in controlled fixtures. APK verification proves static identity and signatures, not ART callback coverage. On the exact admitted APK and supported LSPosed framework, verify all settings with restart, portrait/landscape, keyboard, screen reader, private and external tabs, native fullscreen transitions, touch/selection and stock restoration; check native toolbar dimensions and menu navigation without obstruction. Verify the extension on actual GeckoView, including host grants/revocation, site navigation, forms, text selection, scroll, accessibility, cancellation, SPA changes, import/export and resetting. Android Gradle compilation is hosted-only; unsigned XPI packaging is not signing, installation, or browser-device acceptance. Preserve B01–B05 regressions and use CI/CI24 for hosted qualification.

### B06-HF01 — Android API admission

Immersive mode is available only on Android API 30 and later. The module does not instantiate the immersive controller or resolve its optional lifecycle hooks below API 30. Deferred focus/post acquisition and independent release callbacks each enforce the API boundary before touching platform inset APIs. Other appearance controls remain available subject to their own admission. Android minSdk 26 and fatal lint are unchanged. Failed hosted Android builds now retain full lint reports when generated.
