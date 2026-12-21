---
type: reference
title: Icons
tags: [reference, design]
migrated-from: docs/icons/ICONS.md
---
# Watch Tile Icon System

Every tile button is one composited image: ring, optional glow, label, icon graphic and optional state text, rendered on the watch at 96×96px (`IconCompositor.SIZE`) in the theme accent color.

## Icon Resolution

The icon reference for a slot is resolved in this order (`TileItem.effectiveIcon`):

1. Slot `icon` field (see [Configuration Schema: Slot config fields](Configuration%20Schema.md#slot-config-fields))
2. Item `category` (the `<icon>` in the item definition)
3. `"none"`

The reference is parsed by `IconResolver`:

| Value | Source | Fetch URL |
|-------|--------|-----------|
| `"light"` | openHAB classic (default) | `{server}/icon/light?format=svg&state={state}` |
| `"oh:light"` | openHAB classic (explicit) | `{server}/icon/light?format=svg&state={state}` |
| `"iconify:mdi:lightbulb"` | Iconify API | `https://api.iconify.design/mdi/lightbulb.svg` |
| `"material:lightbulb"` | Iconify (`material-symbols`), gstatic fallback on the watch | `https://api.iconify.design/material-symbols/lightbulb.svg` |

Rules:

- `iconify:` needs both set and name (`iconify:{set}:{name}`); otherwise the whole string is treated as an openHAB icon name.
- `material:` names use `-` for Iconify (`_` is converted). Only the watch falls back to gstatic (`-` → `_`) if Iconify has no such icon.
- openHAB icons are requested with the display item's state (`stateItem` if set) so the server can pick state variants.
- openHAB icon URLs use the placeholder base `https://placeholder.openhab.org`; the authenticated `OkHttpClient` (`AuthInterceptor` + `ServerSelector`) rewrites it to the active server. Iconify and Material use a plain client without auth.
- The phone icon picker offers three sources and stores them as `iconify:mdi:{name}`, `material:{name}`, or a plain openHAB name.

## Rendering Pipeline

```
1. effectiveIcon → IconResolver.resolve(iconRef, state)
2. Raw bytes from LRU cache or network
3. detectFormat: PNG magic bytes, or SVG (<svg, <?xml, or namespace-prefixed <ns:svg)
4. IconCompositor.composite(bytes, format, iconState, themeColor, label, stateText)
   a. Radial glow (ACTIVE only)
   b. Ring
   c. Label at the top, inside the ring
   d. Icon graphic, tinted, shifted for label/state
   e. State text at the bottom
5. Compressed as WebP lossless → inline ProtoLayout image resource (96×96px)
6. On fetch or render failure: fallback image with "?" instead of the graphic. Failures are cached negatively in `IconResolver` (HTTP 404: until reload; other errors: 2 min), so a retry makes no network call while cached. The tile retries after 5s, 30s and 120s, only while it is visible, then stops until the next tile enter, page change or reload
```

Resource IDs are `icon_{page}_{slot}` for regular slots and `icon_nav_{page}_{slot}` for nav buttons (`iconResourceId` in `TapRouting.kt`, used for both registration and layout). Only the current page's icons are composited per resources request.

### Layout inside the 96px image

| Element | Value |
|---------|-------|
| Ring stroke | 4px, theme color |
| Padding ring → content | 12px |
| Label | White, 16px, regular. Longer than 8 chars → first 7 + `…` |
| State text | 14px bold, theme color (`#757575` when INACTIVE). Longer than 8 chars → first 7 + `…` |
| Icon size | 96 − 2×(4+12) = 64px, minus 20px for a label and 20px for state text (min 8px) |

The label is drawn when non-blank and the slot doesn't set `hideLabel`: the slot `label`, else item label, else item name; navigation buttons without an item fall back to the target page's label. With `hideLabel` the label is skipped and the icon is sized as if there were no label. State text rules are in [Configuration Schema: State display](Configuration%20Schema.md#state-display).

### SVG icons

- Rendered with `androidsvg` at the computed icon size
- Namespace-prefixed SVGs are normalized first (`<ns0:svg>` → `<svg>`, prefixed attributes stripped, `xmlns:xlink` added when needed)

### PNG icons

- Decoded with `BitmapFactory` and scaled to the icon size

### Tint

SVG and PNG are both drawn with a `PorterDuff.Mode.SRC_IN` color filter in the theme color, so multi-color icons become a single-color silhouette. Monochrome icons give the best result.

### Three-State Display Model

Enum `IconState` in `data/icon/IconState.kt`.

| State | Glow | Ring alpha | Icon alpha |
|-------|------|-----------|-----------|
| **ACTIVE** | Radial gradient, theme color at alpha 140 (~0.55) → transparent | 255 | 255 |
| **NEUTRAL** | None | 153 (~0.6) | 204 (~0.8) |
| **INACTIVE** | None | 77 (~0.3) | 153 (~0.6) |

When each state is used:

| Slot | Icon state |
|------|------------|
| Any slot before fresh states are loaded after tile enter | INACTIVE |
| `stateDisplay: "color"` | ACTIVE / INACTIVE from the display item (`invertState` respected) |
| `doubleTapStateDisplay: "color"` (and primary not color) | ACTIVE / INACTIVE from the double-tap item |
| `stateDisplay: "value"` or `"none"` without a color source | NEUTRAL |
| Navigation button | ACTIVE or NEUTRAL (see [Tile Pages: Navigation button state](Tile%20Pages.md#navigation-button-state)) |

All states use the theme color; they differ in glow and opacity.

## Caching

| Cache | Size | Key |
|-------|------|-----|
| Raw bytes (`IconResolver`) | LRU, 100 entries | openHAB: `{iconRef}_{state}`; Iconify/Material: `iconRef` |
| Composited images (`IconCompositor`) | LRU, 128 entries | icon content hash, format, icon state, theme color, label, state text, `hideLabel` |
| Disk (`IconDiskCache`, `cacheDir/tile_icons/`) | ~2 MB for raw and composited together, LRU eviction by file mtime (a read refreshes it) | SHA-256 of the memory key, prefixed `raw_` or `comp_` |

Both memory caches fall through to the disk cache, so after the process dies a cold tile open makes no icon network calls, and a theme change re-composites from the stored raw bytes. The disk cache is cleared by `clearAndReload` (Sync to Watch, Reload Items, `/openhab/reload`). Disk errors are treated as cache misses.

If an openHAB icon fetch fails, any cached entry for the same `iconRef` with a different state is reused. The fallback "?" image is cached under its own key.

## Theme Color

The accent color is the watch's `TileTheme` (see [Design System: Theme Presets (shared between watch and phone)](Design%20System.md#theme-presets-shared-between-watch-and-phone)). It drives ring, glow, icon tint and state text. The tile reads it from `ThemeStore.cachedTheme` on every render; changing the theme changes the composite cache key, so icons re-render.

## Icon Sources

### openHAB Classic (`oh:` or no prefix)

- Served by the openHAB server at `/icon/{name}?format=svg&state={state}`
- Server handles dynamic icon selection (e.g., `light-on.svg` vs `light-off.svg`)
- Custom icons in `$OPENHAB_CONF/icons/classic/` override built-in ones
- May return SVG or PNG

**Naming rules for custom icons:**
- Lowercase letters, numbers, hyphens, underscores only
- State variants: `{name}-on.svg`, `{name}-off.svg`, `{name}.svg` (default)
- Number items: `{name}-0.svg`, `{name}-75.svg` (matches equal or next-lowest state)

### Iconify (`iconify:`)

- `https://api.iconify.design/{set}/{name}.svg`, always SVG
- Popular sets: `mdi`, `lucide`, `tabler`, `fa6-solid` (the phone picker searches `mdi`)
- Needs internet access from the watch
- Browse: https://icon-sets.iconify.design/

```
iconify:mdi:lightbulb
iconify:mdi:gate
iconify:lucide:timer
iconify:tabler:fan
```

### Google Material Symbols (`material:`)

- Resolved through Iconify (`material-symbols`), the same source the phone picker shows, so style suffixes such as `-outline`, `-rounded` and `-sharp` work. Google Fonts serves styles as separate font families, so a gstatic URL with a suffix returns 404.
- The watch falls back to the Google Fonts static CDN (outlined, 48px) for names Iconify doesn't know; the phone preview uses Iconify only.
- Browse: https://fonts.google.com/icons

```
material:lightbulb
material:lock
material:thermostat
```

## Custom Icons for the openHAB Server

1. Design a monochrome SVG (single color, transparent background)
2. Keep it simple, recognizable at ~48dp
3. Save to `$OPENHAB_CONF/icons/classic/{name}.svg`
4. Optional: state variants (`{name}-on.svg`, `{name}-off.svg`)

Good watch rendering:

- **Monochrome** — everything is tinted to one color anyway
- **SVG preferred** — scales cleanly; PNGs are rescaled bitmaps
- **Simple geometry** — legible at small size
- **No embedded fonts** — androidsvg has limited font support

## Demo Page

`docs/icons/demo.html` previews custom SVG icons with the CSS themes in `docs/icons/` (amber, blue, green, purple, red, plus an OFF state) and a simulated tile grid. The CSS colors are design mockups (e.g. amber `#FFB300`) and differ from the app's `TileTheme` values.

## Slot Examples

```json
{"position": 1.0, "item": "BDR_Light", "icon": "iconify:mdi:lightbulb", "label": "Bedroom", "stateDisplay": "color"}
{"position": 2.0, "item": "WDR_Light", "icon": "oh:light", "label": "Wardrobe", "stateDisplay": "color"}
{"position": 3.0, "item": "WDR_Delay", "label": "Delay", "stateDisplay": "value"}
{"position": 4.0, "item": "Door_Lock", "icon": "material:lock", "label": "Door", "actionConfirmation": true}
```

Slot 3 has no `icon`, so the item's category is used as an openHAB icon. These go in the `config` object of a `wear:tile-slot` (see [Configuration Schema](Configuration%20Schema.md)). `wearTile` item metadata is not read for the tile.
