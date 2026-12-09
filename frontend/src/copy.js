/* Spanish application-owned copy for the Dispatch Ledger dashboard.
   All user-facing strings live here so the UI stays in Spanish and the copy
   is auditable in one place. Third-party FirebaseUI provider labels remain
   English and are an explicit documented exception (they cannot be localized
   without replacing the auth widget, which is out of scope). */

export const APP_NAME = 'Notificaciones';
export const PAGE_TITLE = 'Registro de envíos';
export const PAGE_INTRO = 'Programa un envío y sigue su entrega en tiempo real.';

export const WORDMARK = 'Notificaciones';
export const SIGN_OUT = 'Cerrar sesión';

export const STATUS_LABELS = {
  scheduled: 'Programada',
  sending: 'Enviando',
  delivered: 'Entregada',
  failed: 'Fallida',
  cancelled: 'Cancelada',
  unknown: 'Estado desconocido',
};

export function statusLabel(status) {
  return STATUS_LABELS[status] || STATUS_LABELS.unknown;
}

export const FILTER_STATUS_ALL = 'Todas';
export const FILTER_LABEL_STATUS = 'Estado';
export const FILTER_LABEL_FROM = 'Desde';
export const FILTER_LABEL_TO = 'Hasta';
export const FILTER_CLEAR_ALL = 'Limpiar filtros';

export const ACTION_SCHEDULE = 'Programar notificación';
export const ACTION_CANCEL = 'Cancelar';
export const ACTION_KEEP = 'Conservar';
export const ACTION_RETRY = 'Reintentar';
export const ACTION_RETRY_NOW = 'Reintentar ahora';

export const EMPTY_STATE_HEADING = 'Aún no hay notificaciones';
export const EMPTY_STATE_BODY =
  'Cuando programes un envío, aparecerá aquí con su estado y su hora local.';
export const EMPTY_STATE_CTA = 'Programar una notificación';
export const FILTERED_EMPTY_HEADING = 'No hay notificaciones que coincidan';
export const FILTERED_EMPTY_BODY = 'Prueba otro estado o rango de fechas.';
export const FILTERED_EMPTY_CTA = 'Limpiar filtros';

export const LIST_ERROR_HEADING = 'No pudimos cargar las notificaciones.';
export const LIST_ERROR_BODY =
  'Revisa tu conexión e inténtalo de nuevo. Tus filtros se mantienen.';


export const OFFLINE_BANNER = 'Estás sin conexión. Tus notificaciones siguen visibles.';
export const OFFLINE_RECONNECTING =
  'Reconectando… Los cambios se actualizarán al reconectar.';
export const OFFLINE_RECOVERED = 'Las actualizaciones en vivo se reanudaron.';
export const OFFLINE_RETRY = 'Reintentar ahora';

export const CONNECTION_LABELS = {
  connecting: 'Conectando…',
  connected: 'En vivo',
  reconnecting: 'Reconectando…',
  disconnected: 'Sin conexión',
};
export const CONNECTION_DETAILS = {
  connecting: 'Estableciendo conexión en tiempo real.',
  connected: 'Las actualizaciones están activas.',
  reconnecting:
    'La conexión se interrumpió. Intentando reconectar automáticamente.',
  disconnected:
    'Las actualizaciones en vivo están detenidas. Tus notificaciones siguen visibles.',
};
export const CONNECTION_PANEL_LABEL = 'Detalle de la conexión en tiempo real';
export const CONNECTION_LAST_UPDATE = 'Última actualización';
export const CONNECTION_RETRY_COUNT = (count) =>
  `${count} ${count === 1 ? 'intento de reconexión' : 'intentos de reconexión'}`;

export const CONFIG_ERROR_HEADING = 'No pudimos iniciar la aplicación';
export const CONFIG_ERROR_BODY =
  'La aplicación no está configurada correctamente. Contacta con quien la administra.';
export const CONFIG_ERROR_DETAILS_LABEL = 'Detalles técnicos';

export const SESSION_EXPIRED =
  'Tu sesión expiró. Vuelve a iniciar sesión para continuar.';

export const DIALOG_CANCEL_TITLE = '¿Cancelar esta notificación?';
export function dialogCancelDescription(notification) {
  return `Se cancelará “${notification.title}”. Esta acción no se puede deshacer.`;
}

export const ANNOUNCE_DELIVERED = (title) =>
  `“${title}” entregada.`;
export const ANNOUNCE_CANCELLED = (title) =>
  `“${title}” cancelada.`;
export const ANNOUNCE_RECONNECTED = OFFLINE_RECOVERED;
export const ANNOUNCE_ERROR_SCHEDULE =
  'No se pudo programar la notificación. Tu borrador sigue aquí; vuelve a intentarlo.';
export const ANNOUNCE_ERROR_LIST =
  'No pudimos cargar las notificaciones. Revisa tu conexión e inténtalo de nuevo.';
export const ANNOUNCE_ERROR_CANCEL_DELIVERED =
  'Esta notificación ya se entregó y no se puede cancelar.';
export const ANNOUNCE_ERROR_CANCEL =
  'No se pudo cancelar la notificación. Inténtalo de nuevo.';

export const TIMEZONE_HINT = 'tu hora local';
export const PLACEHOLDER_NO_DELIVERED = 'Sin entregar';
export const PLACEHOLDER_NO_ATTEMPTS = 'Sin intentos';
export const PLACEHOLDER_NO_METADATA = 'No disponible';

export const USER_BAR_EMAIL_PLACEHOLDER = 'Cuenta';
