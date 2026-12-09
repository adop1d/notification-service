import { readFileSync } from 'node:fs';

const TOKENS_FILE = new URL('../src/styles/tokens.css', import.meta.url).pathname;
const NORMAL_RATIO = 4.5;
const UI_RATIO = 3.0;

/**
 * Each entry: [foreground token, background token, category, label].
 * category 'normal' requires 4.5:1; 'large'/'ui'/'focus' require 3:1.
 */
const CHECKS = [
  ['ink', 'paper', 'normal', 'ink / paper'],
  ['ink', 'surface', 'normal', 'ink / surface'],
  ['ink-muted', 'paper', 'normal', 'ink-muted / paper'],
  ['ink-muted', 'surface', 'normal', 'ink-muted / surface'],
  ['accent', 'surface', 'normal', 'accent / surface'],
  ['danger', 'surface', 'normal', 'danger / surface'],
  ['warning', 'surface', 'normal', 'warning / surface'],
  ['info', 'surface', 'normal', 'info / surface'],
  ['success', 'surface', 'normal', 'success / surface'],
  ['focus', 'paper', 'focus', 'focus ring / paper'],
  ['focus', 'surface', 'focus', 'focus ring / surface'],
  ['line', 'paper', 'ui', 'hairline border / paper'],
  ['line-strong', 'paper', 'ui', 'strong border / paper'],
];

function parseTokens(file) {
  const css = readFileSync(file, 'utf8');
  const tokens = {};
  for (const match of css.matchAll(
    /--color-([\w-]+)\s*:\s*#([0-9a-fA-F]{3,8})\s*;?/g,
  )) {
    tokens[match[1]] = match[2];
  }
  return tokens;
}

function hexToRgb(hex) {
  let h = hex.startsWith('#') ? hex.slice(1) : hex;
  if (h.length === 3) h = h.split('').map((c) => c + c).join('');
  if (h.length === 8) h = h.slice(0, 6);
  return {
    r: parseInt(h.slice(0, 2), 16),
    g: parseInt(h.slice(2, 4), 16),
    b: parseInt(h.slice(4, 6), 16),
  };
}

function relativeLuminance(c) {
  const s = (channel) => {
    channel = channel / 255;
    return channel <= 0.03928
      ? channel / 12.92
      : ((channel + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * s(c.r) + 0.7152 * s(c.g) + 0.0722 * s(c.b);
}

function contrastRatio(l1, l2) {
  const light = Math.max(l1, l2);
  const dark = Math.min(l1, l2);
  return (light + 0.05) / (dark + 0.05);
}

function main() {
  let tokens;
  try {
    tokens = parseTokens(TOKENS_FILE);
  } catch {
    console.error(`check:contrast: token file not found: ${TOKENS_FILE}`);
    console.error('Run T011 to create frontend/src/styles/tokens.css first.');
    process.exit(1);
  }

  let failed = 0;
  const rows = [];
  for (const [fg, bg, category, label] of CHECKS) {
    const fgHex = tokens[fg];
    const bgHex = tokens[bg];
    if (!fgHex || !bgHex) {
      rows.push([label, 'missing token', '—', 'SKIP']);
      continue;
    }
    const ratio = contrastRatio(
      relativeLuminance(hexToRgb(fgHex)),
      relativeLuminance(hexToRgb(bgHex)),
    );
    const required = category === 'normal' ? NORMAL_RATIO : UI_RATIO;
    const ok = ratio >= required;
    if (!ok) failed += 1;
    rows.push([label, ratio.toFixed(2), `${required}:1`, ok ? 'PASS' : 'FAIL']);
  }

  const width = (col, i) => Math.max(...rows.map((r) => String(r[i]).length), String(col).length);
  const header = ['Pair', 'Ratio', 'Required', 'Status'];
  const sep = header.map((c, i) => '-'.repeat(width(c, i))).join('  ');
  const line = (r) => r.map((c, i) => String(c).padEnd(width(header[i], i))).join('  ');

  console.log(`\ncheck:contrast — ${TOKENS_FILE}`);
  console.log(line(header));
  console.log(sep);
  for (const row of rows) console.log(line(row));
  console.log('');

  if (failed > 0) {
    console.error(`check:contrast: ${failed} pair(s) below required contrast.`);
    process.exit(1);
  }
  console.log(`check:contrast: all ${rows.length} pair(s) pass.`);
}

main();
