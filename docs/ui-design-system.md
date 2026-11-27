# UI Design System

All generated HTML pages must follow one warm, premium visual language.

## Palette

| Token | Hex | Purpose |
|---|---|---|
| Page background | `#fbf8f0` | Warm ivory canvas |
| Surface | `#fffdf8` | Pearl-white card surfaces |
| Main text | `#352d20` | High-contrast body text |
| Secondary text | `#82765f` | Helper text and labels |
| Gold | `#bd8b2f` | Primary accents and focus |
| Deep gold | `#8d641e` | Links and interactive text |
| Highlight gold | `#dfb95f` | Chart bars and secondary accents |
| Gold wash | `#f4e8c9` | Pills and subtle controls |
| Border | `#eadfc9` | Cards and dividers |
| Hero | `#514126` → `#82612d` → `#b88a39` | Dark-to-light gold gradient |

## UX rules
- Use ivory backgrounds and pearl-white surfaces. Reserve the strongest gold for hierarchy and focus.
- Maintain readable contrast; never use pale gold for body copy.
- Keep card radius, spacing, borders and shadow consistent across pages.
- Collapse card grids to one column on narrow screens.
- Keep semantic status treatments in muted earth tones within the same warm palette.
- The main dashboard, visual gallery and disabled-state page must share the same theme.
- Treat crawled page text and AI output as untrusted: use `textContent` or escaped HTML, never executable interpolation.
