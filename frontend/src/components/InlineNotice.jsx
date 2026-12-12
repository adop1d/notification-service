import { utilityIcon } from './icons.jsx';

/* Inline success/error/info notice with role="status"/"role="alert", icon,
   border, and no auto-dismiss. Used for schedule confirmations and failures. */
export default function InlineNotice({ kind = 'info', children }) {
  const isAlert = kind === 'error';
  const role = isAlert ? 'alert' : 'status';
  const iconMap = {
    success: 'check',
    error: 'alert-triangle',
    info: 'info',
  };
  return (
    <div
      className={`inline-notice inline-notice--${kind}`}
      role={role}
      aria-live={isAlert ? 'assertive' : 'polite'}
    >
      {utilityIcon(iconMap[kind] || 'info', 20)}
      <span>{children}</span>
    </div>
  );
}
