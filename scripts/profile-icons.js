// Draws the icons of the profiles, for both apps: gui/icons/*.svg and the
// profile_*.xml drawables of the TV app. Run it after changing a drawing:
//   node scripts/profile-icons.js
//
// Each is 100 x 100, shown in a circle: keep the drawing within 45 of its center.
// Paths only use the absolute commands M, L, Q, C, A and Z.
"use strict";
const fs = require("fs");
const path = require("path");

const DARK = "#23263a";
const WHITE = "#ffffff";
const SKIN = "#ffcf9e";

const n = (value) => String(Math.round(value * 100) / 100);

const shape = (d, fill) => ({ d, fill });
const line = (d, stroke, width) => ({ d, stroke, width });

function oval(x, y, rx, ry, fill, degrees = 0) {
  const a = (degrees * Math.PI) / 180;
  const [dx, dy] = [rx * Math.cos(a), rx * Math.sin(a)];
  const arc = (toX, toY) => `A${n(rx)} ${n(ry)} ${n(degrees)} 1 1 ${n(toX)} ${n(toY)}`;
  return shape(`M${n(x - dx)} ${n(y - dy)} ${arc(x + dx, y + dy)} ${arc(x - dx, y - dy)} Z`, fill);
}

const circle = (x, y, r, fill) => oval(x, y, r, r, fill);

function box(x, y, w, h, r, fill) {
  const [right, bottom] = [x + w, y + h];
  return shape(
    `M${x + r} ${y} L${right - r} ${y} Q${right} ${y} ${right} ${y + r} L${right} ${bottom - r} Q${right} ${bottom} ${right - r} ${bottom} `
    + `L${x + r} ${bottom} Q${x} ${bottom} ${x} ${bottom - r} L${x} ${y + r} Q${x} ${y} ${x + r} ${y} Z`,
    fill,
  );
}

// The same on the other side of the face
function mirror(part) {
  const d = part.d.replace(/([MLQCA])([^MLQCAZ]*)/g, (match, command, values) => {
    const numbers = values.trim().split(/[\s,]+/).map(Number);
    if (command === "A") {
      const [rx, ry, degrees, large, sweep, x, y] = numbers;
      return `A${rx} ${ry} ${-degrees} ${large} ${1 - sweep} ${n(100 - x)} ${y} `;
    }
    return `${command}${numbers.map((value, i) => (i % 2 ? value : n(100 - value))).join(" ")} `;
  });
  return { ...part, d: d.trim() };
}

const both = (...parts) => parts.flatMap((part) => [part, mirror(part)]);

// Two eyes that shine, at `apart` from the middle
const eyes = (apart, y, r, color = DARK) => [
  ...both(circle(50 - apart, y, r, color)),
  circle(50 - apart + r * 0.3, y - r * 0.35, r * 0.35, WHITE),
  circle(50 + apart + r * 0.3, y - r * 0.35, r * 0.35, WHITE),
];

const star = (x, y, r, fill) => shape(
  `M${n(x)} ${n(y - r)} Q${n(x)} ${n(y)} ${n(x + r)} ${n(y)} Q${n(x)} ${n(y)} ${n(x)} ${n(y + r)} Q${n(x)} ${n(y)} ${n(x - r)} ${n(y)} Q${n(x)} ${n(y)} ${n(x)} ${n(y - r)} Z`,
  fill,
);

const around = (count, radius, y, draw) => Array.from({ length: count }, (_, i) => {
  const a = (i / count) * 2 * Math.PI;
  return draw(50 + radius * Math.sin(a), y - radius * Math.cos(a));
});

// Background, then the parts from back to front
const ICONS = {
  fox: ["#2f4a8a", [
    ...both(shape("M21 17 L23 52 L48 37 Z", "#f26b21"), shape("M26 27 L28 43 L38 37 Z", DARK)),
    shape("M18 49 Q22 33 50 33 Q78 33 82 49 Q76 71 50 87 Q24 71 18 49 Z", "#f26b21"),
    ...both(shape("M18 49 Q38 50 50 74 L50 87 Q24 71 18 49 Z", WHITE)),
    ...eyes(14, 54, 4.5),
    oval(50, 80, 6, 4.5, DARK),
  ]],
  panda: ["#4bb07f", [
    ...both(circle(25, 29, 12, DARK)),
    oval(50, 54, 34, 31, WHITE),
    ...both(oval(35, 53, 9, 12, DARK, 25)),
    ...both(circle(37, 52, 4.5, WHITE), circle(38, 52, 2.5, DARK)),
    oval(50, 65, 5.5, 4, DARK),
    ...both(line("M50 68 Q50 75 42 74", DARK, 2.5)),
  ]],
  robot: ["#f2a93b", [
    line("M50 28 L50 15", "#8796ab", 4),
    circle(50, 13, 5, "#e94560"),
    box(30, 78, 40, 30, 8, "#8796ab"),
    ...both(box(12, 40, 12, 18, 4, "#8796ab")),
    box(20, 25, 60, 50, 13, "#dfe6ef"),
    box(27, 34, 46, 20, 10, DARK),
    ...both(circle(39, 44, 5.5, "#4fe3ff"), circle(41, 42, 1.8, WHITE)),
    box(36, 61, 28, 7, 3.5, DARK),
    ...both(line("M45 61 L45 68", "#dfe6ef", 2)),
  ]],
  astronaut: ["#1f2350", [
    star(17, 27, 5, "#ffd43b"), star(84, 24, 6, "#ffd43b"), star(88, 66, 4, WHITE), star(11, 64, 3.5, WHITE),
    box(24, 76, 52, 40, 16, "#d5dbe6"),
    ...both(box(13, 42, 10, 18, 4, "#e94560")),
    circle(50, 49, 33, "#f4f6fa"),
    box(25, 33, 50, 34, 17, "#243a73"),
    ...eyes(9, 50, 3.8, WHITE),
    line("M44 58 Q50 63 56 58", WHITE, 2.5),
    line("M32 47 Q33 39 41 38", "#7fa8ff", 3.5),
    circle(41, 89, 3, "#e94560"), circle(50, 89, 3, "#ffd43b"), circle(59, 89, 3, "#4bb07f"),
  ]],
  cat: ["#8b5cf6", [
    ...both(shape("M20 17 L21 54 L46 36 Z", "#3b3d54"), shape("M25 27 L26 43 L37 36 Z", "#ff9ec4")),
    oval(50, 57, 32, 28, "#3b3d54"),
    ...both(oval(36, 53, 8.5, 9, "#ffe14d"), oval(36, 53, 2.6, 7.5, DARK)),
    shape("M45 64 L55 64 L50 70 Z", "#ff9ec4"),
    ...both(
      line("M50 70 Q48 77 41 75", WHITE, 2.2),
      line("M29 66 L13 63", WHITE, 1.8), line("M29 71 L14 74", WHITE, 1.8),
    ),
  ]],
  ninja: ["#e94560", [
    shape("M76 35 L95 24 L91 38 Z", "#4fc3f7"), shape("M76 37 L95 44 L86 53 Z", "#2ba3dc"),
    circle(50, 52, 33, DARK),
    box(22, 43, 56, 21, 10.5, SKIN),
    shape("M20 39 Q50 27 80 39 L79 30 Q50 17 21 30 Z", "#4fc3f7"),
    circle(50, 28, 5, "#f4f6fa"),
    ...eyes(13, 54, 4.5),
    ...both(line("M29 45 L43 50", DARK, 3.5)),
  ]],
  alien: ["#4a2787", [
    ...both(line("M38 22 Q34 13 27 12", "#7be04b", 3.5), circle(26, 12, 4.5, "#ffe14d")),
    shape("M50 17 Q85 17 83 46 Q80 71 50 89 Q20 71 17 46 Q15 17 50 17 Z", "#7be04b"),
    ...both(oval(34, 50, 9, 14, DARK, -28), circle(32, 45, 3, WHITE)),
    line("M43 74 Q50 79 57 74", DARK, 3),
  ]],
  ghost: ["#3b82f6", [
    shape("M21 82 L21 48 Q21 15 50 15 Q79 15 79 48 L79 82 Q74 92 67 84 Q62 77 57 84 Q50 93 43 84 Q38 77 33 84 Q26 92 21 82 Z", WHITE),
    ...both(oval(39, 45, 5.5, 8, DARK), circle(40.5, 41.5, 2, WHITE)),
    ...both(oval(29, 57, 5, 3.2, "#ffb3cd")),
    oval(50, 62, 7, 8.5, DARK),
    oval(50, 66.5, 4.5, 3.5, "#ff7a9e"),
  ]],
  monster: ["#0e9aa7", [
    ...both(shape("M30 34 Q14 30 17 11 Q31 13 40 26 Z", "#fff1c9")),
    circle(50, 56, 33, "#ff6fb5"),
    circle(50, 47, 16, WHITE), circle(50, 47, 9.5, "#5b2bd9"), circle(50, 47, 5, DARK), circle(53, 43, 2.8, WHITE),
    ...both(circle(24, 60, 3, "#e0488f"), circle(29, 68, 2, "#e0488f")),
    shape("M30 68 Q50 71 70 68 Q66 85 50 85 Q34 85 30 68 Z", DARK),
    ...both(shape("M34 68.6 L43 69.4 L38.5 76 Z", WHITE)),
    oval(50, 82, 8, 3, "#ff4d6d"),
  ]],
  unicorn: ["#ff9ecb", [
    circle(24, 35, 12, "#8b5cf6"), circle(19, 52, 12, "#4fc3f7"), circle(24, 69, 11, "#ffe14d"),
    circle(76, 35, 12, "#ffe14d"), circle(81, 52, 12, "#8b5cf6"), circle(76, 69, 11, "#4fc3f7"),
    ...both(shape("M31 38 L26 19 L43 28 Z", WHITE)),
    oval(50, 54, 26, 30, WHITE),
    oval(50, 74, 20, 13, "#ffd6e7"),
    shape("M42 29 L50 6 L58 29 Z", "#ffc31f"),
    line("M45 22 L55 18", "#e39a00", 2), line("M43.5 27.5 L57 23", "#e39a00", 2),
    circle(43, 31, 6, "#8b5cf6"), circle(51, 29, 6, "#4fc3f7"), circle(58, 32, 5.5, "#8b5cf6"),
    ...eyes(13, 52, 5),
    ...both(line("M33 48 L29 45", DARK, 2), oval(44, 73, 2, 2.6, "#e07aa5")),
    line("M44 80 Q50 84 56 80", "#e07aa5", 2.2),
  ]],
  dinosaur: ["#ffb238", [
    shape("M25 27 L13 22 L19 37 Z", "#e94560"), shape("M18 42 L5 42 L14 54 Z", "#e94560"),
    shape("M14 58 L2 62 L12 71 Z", "#e94560"),
    shape("M20 40 Q22 20 46 20 L66 22 Q86 25 86 44 L86 53 Q86 58 80 58 L56 58 Q55 64 60 64 L76 64 Q77 74 65 74 L54 75 Q50 84 54 104 L10 104 Q10 62 20 40 Z", "#3fae5a"),
    shape("M28 104 Q26 82 46 76 L54 75 Q50 84 54 104 Z", "#a8e08a"),
    shape("M60 58 L68 58 L64 63.5 Z", WHITE), shape("M69 58 L77 58 L73 63.5 Z", WHITE),
    circle(48, 36, 8, WHITE), circle(50, 36, 4.5, DARK), circle(51.5, 34.3, 1.6, WHITE),
    oval(78, 37, 2.4, 1.8, "#22713a"),
    circle(28, 52, 3.5, "#2f9349"), circle(37, 60, 2.8, "#2f9349"), circle(26, 65, 2.5, "#2f9349"),
  ]],
  shark: ["#7fd6f7", [
    shape("M50 9 Q85 32 85 72 L85 104 L15 104 L15 72 Q15 32 50 9 Z", "#54708f"),
    shape("M26 104 Q22 58 50 56 Q78 58 74 104 Z", "#f4f6fa"),
    ...eyes(19, 45, 5),
    ...both(line("M24 37 L36 41", DARK, 3), line("M45 26 L46 30", "#38506b", 2.4)),
    shape("M27 67 Q50 58 73 67 Q68 88 50 88 Q32 88 27 67 Z", "#8f1f3a"),
    shape("M29 66.4 L38 63.8 L35 72 Z", WHITE), shape("M39 63.6 L49.5 62.6 L45 72 Z", WHITE),
    shape("M50.5 62.6 L61 63.6 L55 72 Z", WHITE), shape("M62 63.8 L71 66.4 L65 72 Z", WHITE),
    oval(50, 84, 9, 3.2, "#ff7a9e"),
  ]],
  owl: ["#254a66", [
    ...both(shape("M20 14 Q19 34 28 42 L46 28 Z", "#8a5430")),
    oval(50, 57, 33, 36, "#a86a3d"),
    oval(50, 76, 20, 17, "#f0cf9b"),
    ...both(
      circle(35, 47, 15, "#ffe9c4"), circle(35, 47, 9.5, "#ff9f1c"), circle(35, 47, 6, DARK),
      line("M42 73 Q45.5 77 49 73", "#a86a3d", 2.2), line("M37 81 Q40.5 85 44 81", "#a86a3d", 2.2),
    ),
    line("M46.5 81 Q50 85 53.5 81", "#a86a3d", 2.2),
    circle(37, 44.5, 2.2, WHITE), circle(67, 44.5, 2.2, WHITE),
    shape("M44 53 Q50 49 56 53 L50 66 Z", "#ffc31f"),
  ]],
  penguin: ["#9fe0f3", [
    oval(50, 62, 34, 42, "#2a3557"),
    ...both(circle(39, 53, 15, WHITE)),
    oval(50, 78, 24, 26, WHITE),
    ...eyes(11, 51, 4.5),
    ...both(oval(29, 62, 4.5, 3, "#ffb3cd")),
    shape("M42 58 Q50 53 58 58 L50 68 Z", "#ff9f1c"),
    shape("M23 35 Q25 11 50 11 Q75 11 77 35 Z", "#e94560"),
    circle(50, 11, 6, WHITE),
    box(20, 30, 60, 10, 5, WHITE),
  ]],
  lion: ["#2f9e6e", [
    ...around(12, 28, 53, (x, y) => circle(x, y, 10.5, "#c2551a")),
    ...both(circle(29, 34, 8, "#ffc24d"), circle(29, 34, 4, "#e58a2b")),
    circle(50, 54, 27, "#ffc24d"),
    ...eyes(11, 50, 4.5),
    ...both(circle(43, 65, 8.5, "#fff1d6"), circle(40, 66, 1.1, "#8a4a1c"), circle(43, 69, 1.1, "#8a4a1c")),
    shape("M43 56 Q50 53 57 56 L50 64 Z", "#8a3d1c"),
    line("M50 63 L50 68", "#8a3d1c", 2.2),
  ]],
  pirate: ["#14808f", [
    shape("M78 36 L96 30 L91 41 Z", "#c22f49"), shape("M78 39 L93 50 L82 53 Z", "#a82440"),
    circle(50, 55, 31, SKIN),
    shape("M22 65 Q30 92 50 92 Q70 92 78 65 Q64 74 50 70 Q36 74 22 65 Z", "#5a3320"),
    shape("M17 47 Q18 17 50 17 Q82 17 83 47 Q50 34 17 47 Z", "#e94560"),
    circle(34, 30, 3, WHITE), circle(50, 25, 3, WHITE), circle(66, 30, 3, WHITE), circle(43, 35, 2.4, WHITE), circle(59, 35, 2.4, WHITE),
    line("M22 45 L46 53", DARK, 2.5), line("M42 51 L80 45", DARK, 2.5),
    oval(37, 55, 9.5, 8, DARK),
    circle(63, 56, 4.5, DARK), circle(64.3, 54.4, 1.6, WHITE),
    shape("M39 74 Q50 79 61 74 Q59 84 50 84 Q41 84 39 74 Z", WHITE),
    box(52, 76.4, 5, 5, 1, "#ffc31f"),
    line("M81 62 Q87 66 82 71 Q77 71 79 65", "#ffc31f", 2.5),
  ]],
  wizard: ["#3730a3", [
    star(17, 32, 5, "#ffd43b"), star(86, 25, 5, "#ffd43b"), star(88, 70, 3.5, WHITE), star(12, 68, 3.5, WHITE),
    oval(50, 56, 23, 19, SKIN),
    shape("M24 54 Q28 96 50 97 Q72 96 76 54 Q66 70 50 66 Q34 70 24 54 Z", "#eef1f7"),
    ...both(shape("M50 63 Q38 58 30 69 Q42 75 50 67 Z", WHITE)),
    circle(50, 61, 4.5, "#f2ab75"),
    ...eyes(10, 54, 3.8),
    shape("M22 44 Q36 22 58 5 Q59 26 78 44 Q50 36 22 44 Z", "#8b5cf6"),
    star(50, 29, 6, "#ffd43b"), star(61, 36, 3, "#ffd43b"),
    oval(50, 44, 37, 6.5, "#6d3fe0"),
  ]],
  popcorn: ["#22a6b3", [
    ...[[31, 36, 10], [69, 36, 10], [42, 27, 11], [59, 27, 11], [50, 19, 9]].map(([x, y, r]) => circle(x, y, r, "#ffe9a8")),
    ...[[37, 40, 9], [50, 37, 10], [63, 40, 9]].map(([x, y, r]) => circle(x, y, r, "#fff6d6")),
    ...[[34, 33], [47, 25], [61, 31], [51, 38], [66, 40]].map(([x, y]) => circle(x, y, 2.4, "#f0b93a")),
    shape("M23 45 L77 45 L69 91 L31 91 Z", WHITE),
    ...both(shape("M23 45 L34 45 L38.5 91 L31 91 Z", "#e94560")),
    shape("M45 45 L55 45 L54 91 L46 91 Z", "#e94560"),
    ...both(circle(40, 62, 7, WHITE), circle(40.5, 62, 4, DARK)),
    circle(41.8, 60.4, 1.4, WHITE), circle(60.8, 60.4, 1.4, WHITE),
    shape("M39 73 Q50 76 61 73 Q58 84 50 84 Q42 84 39 73 Z", DARK),
    oval(50, 81.5, 5, 2.2, "#ff7a9e"),
  ]],
  frog: ["#f77fa3", [
    ...both(circle(30, 34, 14, "#56bb47")),
    oval(50, 58, 36, 28, "#56bb47"),
    oval(50, 74, 24, 12, "#b6e88b"),
    ...both(circle(30, 33, 9.5, WHITE), circle(31.5, 34, 5.5, DARK)),
    circle(33.4, 31.8, 2, WHITE), circle(70.4, 31.8, 2, WHITE),
    ...both(circle(46, 52, 1.5, "#2c7a26"), oval(24, 62, 5, 3.4, "#ff9eb8")),
    line("M27 61 Q50 80 73 61", "#2c7a26", 3.2),
  ]],
  octopus: ["#12486b", [
    ...both(
      line("M32 58 Q30 76 13 74", "#e8543f", 9), line("M41 62 Q42 84 27 88", "#ff6f59", 9),
      line("M47 64 Q49 80 45 92", "#e8543f", 8),
    ),
    shape("M20 42 Q20 13 50 13 Q80 13 80 42 Q80 56 72 66 Q50 74 28 66 Q20 56 20 42 Z", "#ff6f59"),
    circle(33, 26, 3.5, "#ff9a88"), circle(42, 20, 2.4, "#ff9a88"), circle(66, 24, 3, "#ff9a88"),
    ...both(circle(38, 44, 9, WHITE), circle(39.5, 45, 5.2, DARK)),
    circle(41.5, 43, 1.9, WHITE), circle(62.5, 43, 1.9, WHITE),
    line("M43 58 Q50 64 57 58", DARK, 3),
    circle(12, 30, 3, "#7fd6f7"), circle(18, 21, 2, "#7fd6f7"), circle(87, 34, 2.6, "#7fd6f7"),
  ]],
};

function svg(background, parts) {
  const paths = parts.map(({ d, fill, stroke, width }) => (fill
    ? `  <path fill="${fill}" d="${d}"/>`
    : `  <path fill="none" stroke="${stroke}" stroke-width="${width}" stroke-linecap="round" stroke-linejoin="round" d="${d}"/>`));
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100">\n  <path fill="${background}" d="M0 0 L100 0 L100 100 L0 100 Z"/>\n${paths.join("\n")}\n</svg>\n`;
}

function drawable(background, parts) {
  const color = (hex) => hex.toUpperCase().replace("#", "#FF");
  const paths = [shape("M0 0 L100 0 L100 100 L0 100 Z", background), ...parts].map(({ d, fill, stroke, width }) => {
    const style = fill
      ? `android:fillColor="${color(fill)}"`
      : `android:strokeColor="${color(stroke)}" android:strokeWidth="${width}" android:strokeLineCap="round" android:strokeLineJoin="round"`;
    return `    <path ${style} android:pathData="${d}" />`;
  });
  return `<?xml version="1.0" encoding="utf-8"?>
<!-- Drawn by scripts/profile-icons.js -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="112dp" android:height="112dp"
    android:viewportWidth="100" android:viewportHeight="100">
${paths.join("\n")}
</vector>
`;
}

const ROOT = path.join(__dirname, "..");
const SVG_DIR = path.join(ROOT, "gui", "icons");
const DRAWABLE_DIR = path.join(ROOT, "android", "app", "src", "main", "res", "drawable");
fs.mkdirSync(SVG_DIR, { recursive: true });
for (const [name, [background, parts]] of Object.entries(ICONS)) {
  fs.writeFileSync(path.join(SVG_DIR, `${name}.svg`), svg(background, parts));
  fs.writeFileSync(path.join(DRAWABLE_DIR, `profile_${name}.xml`), drawable(background, parts));
}
console.log(`${Object.keys(ICONS).length} icons`);
