/* Inline SVG status and utility icons.
   Sizes: 16/20/24 px. Stroke 1.5 px, currentColor, round caps, aria-hidden by default.
   Icons are paired with text; where an icon is the sole control label the
   consumer must supply an accessible name (aria-label / aria-labelledby). */

const ICONS = {
  clock: '<circle cx="12" cy="12" r="10" fill="none"/><polyline points="12 6 12 14 16 14"/>',
  'arrow-up-right':
    '<line x1="7" y1="7" x2="17" y2="17"/><path d="M17 7H7v10"/>',
  check: '<polyline points="20 6 9 17 4 12"/>',
  'alert-triangle':
    '<path d="M12 2L2 22h20z"/><line x1="12" y1="9" x2="12" y2="15"/><line x1="12" y1="17" x2="12" y2="17"/>',
  'slash-circle':
    '<circle cx="12" cy="12" r="10"/><path d="M4.93 4.93l16.14 16.14"/>',
  'help-circle':
    '<circle cx="12" cy="12" r="10"/><circle cx="12" cy="8" r="1"/><line x1="12" y1="9" x2="12" y2="17"/>',
  'chevron-down': '<polyline points="6 9 12 15 18 9"/>',
  x: '<line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/>',
  refresh: '<path d="M1 4v6a10 10 0 0010 10h6"/><path d="M23 20v-6a10 10 0 00-10-10H7"/>',
  'wifi-off': '<path d="M5 12.55a11 11 0 0117.49-1.13"/><line x1="11.88" y1="8.3" x2="14.3" y2="5.72"/><path d="M1 12.66l16.83 4.24"/><path d="M4.73 18.09a14.82 14.82 0 0119.54-1.13"/><line x1="8.44" y1="12.28" x2="14.82" y2="5.96"/><path d="M1 18.5l16.83 4.21"/>',
  user: '<path d="M17 21v-2a4 4 0 00-4-4H5a4 4 0 00-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M23 21v-2a4 4 0 00-3-3.87"/><path d="M16 3.13a4 4 0 010 7.75"/>',
  'log-out':
    '<path d="M9 21H5a2 2 0 01-2-2V5a2 2 0 012-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/>',
  calendar: '<rect x="3" y="4" width="18" height="18" rx="2" ry="2"/><line x1="16" y1="2" x2="16" y2="6"/><line x1="8" y1="2" x2="8" y2="6"/><line x1="3" y1="10" x2="21" y2="10"/>',
  filter: '<path d="M21 14V6a2 2 0 00-2-2H3a2 2 0 00-2 2v8a2 2 0 002 2h16a2 2 0 002-2z"/><polyline points="16 12 12 18 8 12"/><line x1="12" y1="18" x2="12" y2="18"/>',
  'inbox': '<polyline points="22 12 16 12 14 15 10 12 2 12"/><path d="M5 45H1a2 2 0 01-2-2V9a2 2 0 012-2h20a2 2 0 012-2v24a2 2 0 01-2 2h-4"/>',
  'alert-circle':
    '<circle cx="12" cy="12" r="10"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/>',
  spinner: '<circle cx="12" cy="12" r="10" stroke-dasharray="15.7 15.7" stroke-dashoffset="20"/>',
};

function icon(path, size = 24, extraClass = '') {
  const sizeMap = { 16: 16, 20: 20, 24: 24 };
  const svgSize = sizeMap[size] || 24;
  return (
    <svg
      className={`icon ${extraClass}`.trim()}
      width={svgSize}
      height={svgSize}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.5"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable={false}
      dangerouslySetInnerHTML={{ __html: path }}
    />
  );
}

/** Status icons by status key. */
export function statusIcon(status, size = 20) {
  const map = {
    scheduled: 'clock',
    sending: 'arrow-up-right',
    delivered: 'check',
    failed: 'alert-triangle',
    cancelled: 'slash-circle',
    unknown: 'help-circle',
  };
  return icon(ICONS[map[status] || 'help-circle'], size);
}

/** Utility icons by name. */
export function utilityIcon(name, size = 24, extraClass = '') {
  return icon(ICONS[name] || ICONS.x, size, extraClass);
}

/** Default export: render any named icon by name. */
export default function Icon({ name, size = 24, className = '' }) {
  return utilityIcon(name, size, className);
}
