/* Phosphor Icons (duotone) for status and utility marks.
   Sizes: 16/20/24 px. Icons are decorative by default; where an icon is the
   sole control label the consumer must supply an accessible name. */

import { ClockIcon } from '@phosphor-icons/react/dist/csr/Clock';
import { ArrowUpRightIcon } from '@phosphor-icons/react/dist/csr/ArrowUpRight';
import { CheckIcon } from '@phosphor-icons/react/dist/csr/Check';
import { CheckCircleIcon } from '@phosphor-icons/react/dist/csr/CheckCircle';
import { WarningIcon } from '@phosphor-icons/react/dist/csr/Warning';
import { ProhibitIcon } from '@phosphor-icons/react/dist/csr/Prohibit';
import { QuestionIcon } from '@phosphor-icons/react/dist/csr/Question';
import { CaretDownIcon } from '@phosphor-icons/react/dist/csr/CaretDown';
import { CaretLeftIcon } from '@phosphor-icons/react/dist/csr/CaretLeft';
import { CaretRightIcon } from '@phosphor-icons/react/dist/csr/CaretRight';
import { XIcon } from '@phosphor-icons/react/dist/csr/X';
import { ArrowsClockwiseIcon } from '@phosphor-icons/react/dist/csr/ArrowsClockwise';
import { WifiSlashIcon } from '@phosphor-icons/react/dist/csr/WifiSlash';
import { UserIcon } from '@phosphor-icons/react/dist/csr/User';
import { SignOutIcon } from '@phosphor-icons/react/dist/csr/SignOut';
import { CalendarBlankIcon } from '@phosphor-icons/react/dist/csr/CalendarBlank';
import { FunnelSimpleIcon } from '@phosphor-icons/react/dist/csr/FunnelSimple';
import { TrayIcon } from '@phosphor-icons/react/dist/csr/Tray';
import { WarningCircleIcon } from '@phosphor-icons/react/dist/csr/WarningCircle';
import { InfoIcon } from '@phosphor-icons/react/dist/csr/Info';
import { CircleNotchIcon } from '@phosphor-icons/react/dist/csr/CircleNotch';

const ICONS = {
  clock: ClockIcon,
  'arrow-up-right': ArrowUpRightIcon,
  check: CheckIcon,
  'check-circle': CheckCircleIcon,
  'alert-triangle': WarningIcon,
  'slash-circle': ProhibitIcon,
  'help-circle': QuestionIcon,
  'chevron-down': CaretDownIcon,
  'caret-left': CaretLeftIcon,
  'caret-right': CaretRightIcon,
  x: XIcon,
  refresh: ArrowsClockwiseIcon,
  'wifi-off': WifiSlashIcon,
  user: UserIcon,
  'log-out': SignOutIcon,
  calendar: CalendarBlankIcon,
  filter: FunnelSimpleIcon,
  inbox: TrayIcon,
  'alert-circle': WarningCircleIcon,
  info: InfoIcon,
  spinner: CircleNotchIcon,
};

function icon(name, size = 24, extraClass = '') {
  const Glyph = ICONS[name] || XIcon;
  return (
    <Glyph
      className={`icon ${extraClass}`.trim()}
      size={size}
      weight="duotone"
      color="currentColor"
      aria-hidden="true"
      focusable="false"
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
    undelivered: 'alert-triangle',
    cancelled: 'slash-circle',
    unknown: 'help-circle',
  };
  return icon(map[status] || 'help-circle', size);
}

/** Utility icons by name. */
export function utilityIcon(name, size = 24, extraClass = '') {
  return icon(name, size, extraClass);
}

/** Default export: render any named icon by name. */
export default function Icon({ name, size = 24, className = '' }) {
  return utilityIcon(name, size, className);
}
