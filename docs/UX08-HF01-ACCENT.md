# UX08-HF01 — Native accent integration

Target: original Iceraven 2.52.0 arm64 APK, SHA-256 `b04d16444a53435652ed34f60c6824fe6a68f77ee532e7817fd416b5460c7d17`. Module only; no APK modification. The existing Material 3 palette hooks do not supply `localAcornGradients` consumed by `AnimatedProgressBar`. The exact `ProvideAcornTokens` provider and immutable scheme/gradient/stop constructors are admitted by the compatibility profile.

The adapter recognizes the original color palette and gradient scheme together, including the shared dark/OLED gradient identity. It rebuilds only chromatic stops in `accent`, `tabOutline`, `cfr` and `accentSubtle`, retaining type/direction, position, alpha, neutral and transparent stops and `privacyMask`. In the reviewed APK, `accentSubtle` is transparent; no colored stops are invented. Text-selection and selected-surface neutral tokens, security/error colors and private/unknown schemes remain native. Invalid layouts fail closed. The bounded weak identity cache prevents repeat transformations; Stock, disabled features and unsupported Material You return stock, including a previously produced replacement when encountered. Existing solid palette hooks remain in place. The Compose gradient parameter dirty bits are cleared when its identity changes. Material You uses Android API 31+ system accent resources; otherwise stock. The preview is illustrative, not a readback of browser rendering.

The legacy `progress_gradient.xml` belongs to the horizontal progress style. The reviewed APK's legacy toolbar progress view is initially GONE, and no active page-loading use was established; the actual animated page-load path is Compose. Do not globally replace resources or arbitrary purple pixels. Generic legacy native widgets are not claimed recolored.

## Acceptance (pending on installed browser)

- Slow and fast navigation with Custom red, green, blue, black and white, in light, dark, OLED and system theme. Check actual moving loading bar and tab outline, contextual recommendations where available, unchanged stops, animation timing and readability.
- Material You on API 31+, changed system wallpaper/theme; unsupported API remains stock. Compare preview to requested configuration without treating it as actual readback.
- Switch normal/private tabs, inspect private mask, security/error colors, selected text, neutral fades and inaccessible/unknown theme fallback.
- Switch colors repeatedly, restore Stock, disable module feature, recreate activity, restart process; confirm original palette and no retained replacement. Test navigation, background/foreground, portrait/landscape, reduced motion, large text and TalkBack.
- Record target APK/version, module APK identity, configuration revision, screenshots and hook state. A JVM reflection fixture, source compile or static DEX proof does not qualify physical LSPosed/Gecko rendering.
