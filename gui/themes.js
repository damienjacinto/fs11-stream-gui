// The themes of the app: five for each of its sides, the first one being the
// default. The Android TV app has the same ones, in Theme.kt.
"use strict";

const THEMES = {
  stream: {
    midnight: { background: "#1a1a2e", surface: "#16213e", panel: "#131a33", line: "#0f3460", accent: "#e94560", onAccent: "#eeeeee", muted: "#99bbbb" },
    graphite: { background: "#232427", surface: "#2d2f33", panel: "#282a2d", line: "#43464c", accent: "#c4c8d0", onAccent: "#232427", muted: "#a9adb5" },
    slate: { background: "#21272e", surface: "#2b333c", panel: "#262d35", line: "#41505e", accent: "#9db8d2", onAccent: "#1b2630", muted: "#a5b3c0" },
    sand: { background: "#2a2623", surface: "#35302c", panel: "#2f2b27", line: "#524a42", accent: "#d6bfa3", onAccent: "#2e2519", muted: "#b8aca0" },
    charcoal: { background: "#121212", surface: "#1e1e1e", panel: "#181818", line: "#333333", accent: "#e94560", onAccent: "#eeeeee", muted: "#aaaaaa" },
  },
  anime: {
    jade: { background: "#0a1f1c", surface: "#10302b", panel: "#0d2823", line: "#1b4f46", accent: "#2dd4a7", onAccent: "#06231c", muted: "#99bbbb" },
    sakura: { background: "#2a2428", surface: "#362e33", panel: "#30292e", line: "#554650", accent: "#dbaebf", onAccent: "#33212a", muted: "#bdadb5" },
    lavender: { background: "#26252d", surface: "#31303a", panel: "#2b2a33", line: "#4c4a5c", accent: "#b9b0d9", onAccent: "#252138", muted: "#aeabbd" },
    sage: { background: "#232825", surface: "#2e3531", panel: "#282e2b", line: "#45524b", accent: "#a9c7b0", onAccent: "#1d2a22", muted: "#a7b3ab" },
    charcoal: { background: "#121212", surface: "#1e1e1e", panel: "#181818", line: "#333333", accent: "#2dd4a7", onAccent: "#06231c", muted: "#aaaaaa" },
  },
  children: {
    honey: { background: "#221b0f", surface: "#2e2516", panel: "#282012", line: "#54431f", accent: "#ffc24b", onAccent: "#2e2208", muted: "#c2b48f" },
    peach: { background: "#2b2320", surface: "#372d29", panel: "#312825", line: "#57463f", accent: "#e8b59a", onAccent: "#38231a", muted: "#bfaca3" },
    sky: { background: "#1f272c", surface: "#29343a", panel: "#242e33", line: "#40525c", accent: "#9fcbe0", onAccent: "#17282f", muted: "#a6b6be" },
    candy: { background: "#2a232b", surface: "#362d37", panel: "#302831", line: "#544556", accent: "#d8aed6", onAccent: "#321f31", muted: "#bbabba" },
    charcoal: { background: "#121212", surface: "#1e1e1e", panel: "#181818", line: "#333333", accent: "#ffc24b", onAccent: "#2e2208", muted: "#aaaaaa" },
  },
};

// The name of a theme of this side: the one saved or, if there is none, the default
function themeName(saved, side) {
  const themes = THEMES[side];
  return Object.hasOwn(themes, saved) ? saved : Object.keys(themes)[0];
}

// Give an element the colors of a theme, as the CSS variables --background, --on-accent…
function colorWith(element, name, side) {
  for (const [key, color] of Object.entries(THEMES[side][themeName(name, side)])) {
    element.style.setProperty(`--${key.replace(/[A-Z]/g, (letter) => `-${letter.toLowerCase()}`)}`, color);
  }
}

// The same for the whole page
const applyTheme = (name, side) => colorWith(document.documentElement, name, side);

if (typeof module !== "undefined") module.exports = { THEMES, themeName, applyTheme, colorWith };
