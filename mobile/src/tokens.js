/**
 * Piko editorial-minimal tokens for JS/TS surfaces
 * (Tauri webview helpers, future React Native / desktop web).
 * Keep in sync with tokens.json / tokens.css.
 */

export const colors = {
  canvas: "#F5F5F7",
  ink: "#29282E",
  inkAlt: "#24252B",
  coral: "#F45B36",
  coralHover: "#E94B29",
  coralSoft: "#FFF0E9",
  pink: "#F5B4C7",
  peach: "#F8D2A6",
  lavender: "#D8D5F2",
  yellow: "#F5D66B",
  surface: "#FFFFFF",
  muted: "#929197",
  mutedAlt: "#A5A5A9",
  border: "#ECEBED",
  onAccent: "#FFFFFF",
};

export const typography = {
  display: '"Cormorant Garamond", "Iowan Old Style", Georgia, serif',
  body: '"DM Sans", "Avenir Next", "Segoe UI", sans-serif',
  scale: {
    hero: "clamp(48px, 8vw, 88px)",
    section: { desktop: 48, mobile: 34 },
    card: { desktop: 32, mobile: 26 },
    body: { desktop: 16, mobile: 15 },
    caption: 12,
    button: 14,
  },
};

export const radius = {
  sm: 8,
  md: 14,
  lg: 22,
  xl: 30,
  pill: 999,
};

export const space = {
  xs: 4,
  sm: 8,
  md: 16,
  lg: 24,
  xl: 40,
  xxl: 64,
};

export const shadow = {
  card: "0 12px 40px rgba(41, 40, 46, 0.06)",
  cardHover: "0 18px 48px rgba(41, 40, 46, 0.09)",
  soft: "0 4px 16px rgba(41, 40, 46, 0.05)",
  accent: "0 8px 24px rgba(244, 91, 54, 0.28)",
};

export const gradient = {
  hero:
    "linear-gradient(180deg, rgba(245, 180, 199, 0.45) 0%, rgba(248, 210, 166, 0.35) 28%, rgba(216, 213, 242, 0.28) 55%, rgba(245, 245, 247, 0) 100%)",
};

export const motion = {
  fast: 150,
  base: 220,
  slow: 360,
  ease: "cubic-bezier(0.22, 1, 0.36, 1)",
};

/** Flat theme object for quick spread into style systems */
export const theme = {
  colors,
  typography,
  radius,
  space,
  shadow,
  gradient,
  motion,
};

export default theme;
