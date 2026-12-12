import { describe, it, expect } from 'vitest';
import { CATALOGUES } from '../src/copy.js';

function flatten(value, prefix = '', out = {}) {
  if (value && typeof value === 'object' && !Array.isArray(value)) {
    for (const [key, child] of Object.entries(value)) {
      flatten(child, prefix ? `${prefix}.${key}` : key, out);
    }
    return out;
  }
  out[prefix] = value;
  return out;
}

describe('US6 translation completeness (translation-completeness.test.jsx)', () => {
  it('Spanish and English catalogues have exactly the same keys', () => {
    const es = flatten(CATALOGUES.es);
    const en = flatten(CATALOGUES.en);

    expect(Object.keys(en).sort()).toEqual(Object.keys(es).sort());
  });

  it('has no empty strings and no missing function values', () => {
    for (const [locale, catalogue] of Object.entries(CATALOGUES)) {
      for (const [key, value] of Object.entries(flatten(catalogue))) {
        expect(value, `${locale}.${key}`).toBeTruthy();
        expect(
          ['string', 'function'],
          `${locale}.${key} has unsupported type`,
        ).toContain(typeof value);
      }
    }
  });
});
