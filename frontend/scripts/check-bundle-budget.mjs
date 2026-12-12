import { readFileSync } from 'node:fs';
import { gzipSync } from 'node:zlib';

const DIST = new URL('../dist', import.meta.url).pathname;
const INDEX = new URL('../dist/index.html', import.meta.url).pathname;
const BUDGET_KB = 200;

/**
 * Parses dist/index.html for entry module scripts and modulepreloads,
 * gzips each asset, sums them, and reports the auth chunk separately.
 * Exits non-zero when the total exceeds BUDGET_KB gzip.
 */
function assetUrls(html) {
  const urls = new Set();
  // <script src="..."> and <link rel="modulepreload" href="..." as="script">
  for (const match of html.matchAll(
    /<(?:script[^>]*src=["']([^"']+)["']|link[^>]*href=["']([^"']+)["'])[^>]*>/gi,
  )) {
    const url = match[1] || match[2];
    if (url && !/^https?:\/\//i.test(url)) urls.add(url);
  }
  return [...urls];
}

function gzipSize(path) {
  return Buffer.byteLength(gzipSync(readFileSync(path)));
}

function main() {
  let html;
  try {
    html = readFileSync(INDEX, 'utf8');
  } catch {
    console.error(`check:bundle: ${INDEX} not found. Run npm run build first.`);
    process.exit(1);
  }

  const urls = assetUrls(html);
  let totalBytes = 0;
  let authBytes = 0;
  const rows = [];

  for (const url of urls) {
    const path = new URL(url.replace(/^\//, ''), `file://${DIST}/`).pathname;
    let bytes = 0;
    try {
      bytes = gzipSize(path);
    } catch {
      rows.push([url, 'missing', 'SKIP']);
      continue;
    }
    totalBytes += bytes;
    const isAuth = /auth|firebaseui/i.test(url);
    if (isAuth) authBytes += bytes;
    rows.push([url, `${(bytes / 1024).toFixed(2)} KB`, isAuth ? 'auth' : 'entry']);
  }

  const totalKB = totalBytes / 1024;
  const authKB = authBytes / 1024;
  const width = (col, i) =>
    Math.max(...rows.map((r) => String(r[i]).length), String(col).length);
  const header = ['Asset', 'Gzip', 'Kind'];
  const sep = header.map((c, i) => '-'.repeat(width(c, i))).join('  ');
  const line = (r) => r.map((c, i) => String(c).padEnd(width(header[i], i))).join('  ');

  console.log(`\ncheck:bundle — ${INDEX}`);
  console.log(line(header));
  console.log(sep);
  for (const row of rows) console.log(line(row));
  console.log(`Total entry gzip: ${totalKB.toFixed(2)} KB (budget ${BUDGET_KB} KB)`);
  console.log(`Auth chunk gzip:  ${authKB.toFixed(2)} KB (reported separately)`);
  console.log('');

  if (totalKB > BUDGET_KB) {
    console.error(
      `check:bundle: total ${totalKB.toFixed(2)} KB exceeds ${BUDGET_KB} KB budget.`,
    );
    process.exit(1);
  }
  console.log(`check:bundle: within budget (${totalKB.toFixed(2)} KB ≤ ${BUDGET_KB} KB).`);
}

main();
