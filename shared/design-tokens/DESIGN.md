# Piko design system — editorial minimal

Calm, premium UI inspired by mymind: warm pastel wash at the top, off-white canvas, deep charcoal type, Cormorant Garamond display + DM Sans body, soft white cards, coral primary actions.

This folder is the **source of truth**. Mirror into consumers rather than inventing parallel palettes.

## Tokens

| Token | Value | Use |
|---|---|---|
| canvas | `#F5F5F7` | Page / screen background |
| ink | `#29282E` | Primary text |
| coral | `#F45B36` | Primary buttons, user bubbles, key accents |
| coral hover | `#E94B29` | Pressed / hover primary |
| coral soft | `#FFF0E9` | Soft fills, permission tips |
| pink / peach / lavender / yellow | accents | Nav dots, hero gradient stops — sparingly |
| surface | `#FFFFFF` | Cards, inputs, bot bubbles |
| muted | `#929197` | Captions, meta |
| border | `#ECEBED` | Hairlines only |

**Type:** hero `clamp(48–88)`, section `48/34`, card `32/26`, body `16/15`, caption `12`, button `14`.

**Radius:** sm 8 · md 14 · lg 22 · xl 30 · pill 999.

**Shadow:** soft card lifts only — never heavy black drop shadows.

## Do

- Large serif headlines with generous whitespace
- Soft pastel gradient near the **top** of the first viewport
- White surfaces on light grey canvas
- Coral for primary actions
- Rounded imagery / soft cards
- Subtle transitions (`~150–220ms`)

## Don’t

- Gradients everywhere or competing accent clusters
- Heavy black shadows or dense dashboards
- Serif on tiny UI labels / buttons
- Excessive glassmorphism
- Default “AI purple” or cream+terracotta looks that fight this system

## Files

| File | Role |
|---|---|
| `tokens.json` | Machine-readable values |
| `tokens.css` | CSS variables + Google Fonts import |
| `tokens.js` | ESM theme object for JS surfaces |

## Consumers

- **Tauri mobile** (`mobile/src/`) — imports `tokens.css`
- **Native Android** (`android/.../res/values/`) — colors / dimens / themes mapped from these tokens; fonts in `res/font/`
- **Marketing site** (`site/`) — shared CSS variables
- **Desktop Tk** (`piko/ui.py`) — color constants aligned to tokens

## Brand note

On branded first viewports: brand name is a hero-level signal (serif wordmark), one calm composition, coral CTA — not a dashboard of stats.
