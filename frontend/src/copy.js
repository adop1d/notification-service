/* Application-owned copy for the Dispatch Ledger dashboard, in Spanish and
   English. Both catalogues expose exactly the same keys so a missing
   translation fails the completeness test. Third-party FirebaseUI provider
   labels remain English and are an explicit documented exception (they cannot
   be localized without replacing the auth widget, which is out of scope). */

const es = {
  APP_NAME: 'Notificaciones',
  PAGE_TITLE: 'Registro de envíos',
  PAGE_INTRO: 'Programa un envío y sigue su entrega en tiempo real.',

  WORDMARK: 'Notificaciones',
  SIGN_OUT: 'Cerrar sesión',
  THEME_TO_DARK: 'Cambiar a modo oscuro',
  THEME_TO_LIGHT: 'Cambiar a modo claro',
  THEME_DARK: 'Oscuro',
  THEME_LIGHT: 'Claro',
  LANGUAGE_LABEL: 'Idioma',
  LANG_ES: 'Español',
  LANG_EN: 'English',
  LANG_ES_SHORT: 'ES',
  LANG_EN_SHORT: 'EN',

  SKIP_LINK: 'Saltar al contenido principal',
  ACTIVITY_HEADING: 'Actividad',
  REFRESHING: 'Actualizando…',

  STATUS_LABELS: {
    scheduled: 'Programada',
    sending: 'Enviando',
    delivered: 'Entregada',
    failed: 'Fallida',
    undelivered: 'No entregada',
    cancelled: 'Cancelada',
    unknown: 'Estado desconocido',
  },
  statusLabel(status) {
    return this.STATUS_LABELS[status] || this.STATUS_LABELS.unknown;
  },

  FILTER_STATUS_ALL: 'Todas',
  FILTER_LABEL_STATUS: 'Estado',
  FILTER_LABEL_FROM: 'Desde',
  FILTER_LABEL_TO: 'Hasta',
  FILTER_CLEAR_ALL: 'Limpiar filtros',
  FILTERS_REGION: 'Filtros de actividad',
  FILTER_RANGE_ERROR:
    'La fecha "Desde" debe ser anterior a la fecha "Hasta"',
  resultCount(count) {
    return `${count} ${count === 1 ? 'resultado' : 'resultados'}`;
  },
  fromDate(text) {
    return `desde ${text}`;
  },
  toDate(text) {
    return `hasta ${text}`;
  },

  ACTION_SCHEDULE: 'Programar notificación',
  ACTION_CANCEL: 'Cancelar',
  cancelAria(title) {
    return `Cancelar ${title}`;
  },
  ACTION_KEEP: 'Conservar',
  ACTION_CONFIRM: 'Confirmar',
  ACTION_PROCESSING: 'Procesando…',
  ACTION_RETRY: 'Reintentar',
  ACTION_RETRY_NOW: 'Reintentar ahora',

  CANCEL_ROW_NOTICE: 'Notificación cancelada',
  FALLBACK_NOTIFICATION_TITLE: 'Notificación',

  EMPTY_STATE_HEADING: 'Aún no hay notificaciones',
  EMPTY_STATE_BODY:
    'Cuando programes un envío, aparecerá aquí con su estado y su hora local.',
  EMPTY_STATE_CTA: 'Programar una notificación',
  FILTERED_EMPTY_HEADING: 'No hay notificaciones que coincidan',
  FILTERED_EMPTY_BODY: 'Prueba otro estado o rango de fechas.',
  FILTERED_EMPTY_CTA: 'Limpiar filtros',

  LIST_ERROR_HEADING: 'No pudimos cargar las notificaciones.',
  LIST_ERROR_BODY:
    'Revisa tu conexión e inténtalo de nuevo. Tus filtros se mantienen.',

  DETAILS_LABEL: 'Detalles técnicos',
  DETAILS_STATUS: 'Estado',
  DETAILS_CHANNEL: 'Canal',
  DETAILS_ERROR_CODE: 'Código de error',
  DETAILS_ATTEMPTS: 'Intentos',
  DETAILS_DELIVERED: 'Entregado',
  DETAILS_ID: 'Identificador',
  DETAILS_ERROR: 'Motivo',
  CARD_SCHEDULED: 'Programada para',
  CARD_DELIVERED: 'Entregada el',
  PAGINATION_LABEL: 'Paginación de actividad',
  PAGINATION_PREV: 'Página anterior',
  PAGINATION_NEXT: 'Página siguiente',
  PAGINATION_STATUS(page, pageCount, start, end, total) {
    return `Página ${page} de ${pageCount} · ${start}–${end} de ${total}`;
  },
  PAGINATION_PAGE(number) {
    return `Página ${number}`;
  },
  LOADING_NOTIFICATIONS: 'Cargando notificaciones…',
  TOAST_DELIVERED: 'Notificación entregada',

  OFFLINE_BANNER: 'Estás sin conexión. Tus notificaciones siguen visibles.',
  OFFLINE_RECONNECTING:
    'Reconectando… Los cambios se actualizarán al reconectar.',
  OFFLINE_RECOVERED: 'Las actualizaciones en vivo se reanudaron.',
  OFFLINE_RETRY: 'Reintentar ahora',

  CONNECTION_LABELS: {
    connecting: 'Conectando…',
    connected: 'En vivo',
    reconnecting: 'Reconectando…',
    disconnected: 'Sin conexión',
  },
  CONNECTION_DETAILS: {
    connecting: 'Estableciendo conexión en tiempo real.',
    connected: 'Las actualizaciones están activas.',
    reconnecting:
      'La conexión se interrumpió. Intentando reconectar automáticamente.',
    disconnected:
      'Las actualizaciones en vivo están detenidas. Tus notificaciones siguen visibles.',
  },
  CONNECTION_PANEL_LABEL: 'Detalle de la conexión en tiempo real',
  CONNECTION_LAST_UPDATE: 'Última actualización',
  connectionRetryCount(count) {
    return `${count} ${
      count === 1 ? 'intento de reconexión' : 'intentos de reconexión'
    }`;
  },

  CONFIG_ERROR_HEADING: 'No pudimos iniciar la aplicación',
  CONFIG_ERROR_BODY:
    'La aplicación no está configurada correctamente. Contacta con quien la administra.',
  CONFIG_ERROR_DETAILS_LABEL: 'Detalles técnicos',

  SESSION_EXPIRED:
    'Tu sesión expiró. Vuelve a iniciar sesión para continuar.',

  DIALOG_CANCEL_TITLE: '¿Cancelar esta notificación?',
  dialogCancelDescription(notification) {
    return `Se cancelará “${notification.title}”. Esta acción no se puede deshacer.`;
  },

  ANNOUNCE_DELIVERED(title) {
    return `“${title}” entregada.`;
  },
  ANNOUNCE_CANCELLED(title) {
    return `“${title}” cancelada.`;
  },
  ANNOUNCE_RECONNECTED: 'Las actualizaciones en vivo se reanudaron.',
  ANNOUNCE_ERROR_SCHEDULE:
    'No se pudo programar la notificación. Tu borrador sigue aquí; vuelve a intentarlo.',
  ANNOUNCE_ERROR_LIST:
    'No pudimos cargar las notificaciones. Revisa tu conexión e inténtalo de nuevo.',
  ANNOUNCE_ERROR_CANCEL_DELIVERED:
    'Esta notificación ya se entregó y no se puede cancelar.',
  ANNOUNCE_ERROR_CANCEL:
    'No se pudo cancelar la notificación. Inténtalo de nuevo.',

  TIMEZONE_HINT: 'tu hora local',
  PLACEHOLDER_NO_DELIVERED: 'Sin entregar',
  PLACEHOLDER_NO_ATTEMPTS: 'Sin intentos',
  PLACEHOLDER_NO_METADATA: 'No disponible',
  placeholder(kind) {
    if (kind === 'deliveredAt' || kind === 'delivered') {
      return this.PLACEHOLDER_NO_DELIVERED;
    }
    if (kind === 'attempts') return this.PLACEHOLDER_NO_ATTEMPTS;
    return this.PLACEHOLDER_NO_METADATA;
  },

  SCHEDULE_HEADING: 'Programar una notificación',
  SCHEDULE_TITLE_LABEL: 'Título',
  SCHEDULE_BODY_LABEL: 'Cuerpo',
  SCHEDULE_AT_LABEL: 'Programar en (local)',
  SCHEDULE_CHANNEL_LABEL: 'Canal de entrega',
  CHANNEL_WEBSOCKET: 'Panel en vivo',
  CHANNEL_EMAIL: 'Correo electrónico',
  CHANNEL_WEBPUSH: 'Notificación push',
  channelLabel(channel) {
    if (channel === 'email') return this.CHANNEL_EMAIL;
    if (channel === 'webpush') return this.CHANNEL_WEBPUSH;
    return this.CHANNEL_WEBSOCKET;
  },
  DELIVERY_PREFERENCES_HEADING: 'Canales externos',
  DELIVERY_PREFERENCES_INTRO:
    'Activa el correo o las notificaciones push para recibir avisos aunque el panel esté cerrado.',
  DELIVERY_EMAIL_LABEL: 'Correo verificado',
  DELIVERY_EMAIL_ENABLE: 'Activar correo',
  DELIVERY_EMAIL_DISABLE: 'Desactivar correo',
  DELIVERY_PUSH_ENABLE: 'Activar push',
  DELIVERY_PUSH_DISABLE: 'Desactivar push',
  DELIVERY_ACTIVE_DESTINATION: 'Destino activo',
  DELIVERY_NONE: 'Sin destino activo',
  DELIVERY_UPDATING: 'Actualizando…',
  DELIVERY_CHANNEL_NOT_ACTIVE:
    'Este canal no está activo en este despliegue.',
  DELIVERY_CONSENT_REQUIRED: 'Necesitas un destino activo para programar en este canal.',
  DELIVERY_ERROR: 'No se pudo actualizar el destino. Inténtalo de nuevo.',
  DELIVERY_PUSH_UNSUPPORTED: 'Este navegador no admite notificaciones push.',
  DELIVERY_PUSH_DENIED: 'Permiso de notificaciones denegado.',
  DELIVERY_EMAIL_UNVERIFIED: 'Verifica tu correo antes de activar este canal.',
  SCHEDULE_SUBMIT: 'Programar',
  SCHEDULE_SUBMITTING: 'Programando…',
  SCHEDULE_LIVE_HINT:
    'La entrega es en vivo: el panel debe estar abierto para recibir la notificación.',
  scheduleSuccess(title) {
    return `Notificación programada para ${title}`;
  },
  VALIDATION_REQUIRED: 'Título y cuerpo son obligatorios',
  validationTitleLength(max) {
    return `El título debe tener entre 1 y ${max} caracteres`;
  },
  VALIDATION_TIME_REQUIRED: 'La hora programada es obligatoria',
  VALIDATION_TIME_FUTURE: 'La hora programada debe ser futura',

  USER_BAR_EMAIL_PLACEHOLDER: 'Cuenta',
};

const en = {
  APP_NAME: 'Notifications',
  PAGE_TITLE: 'Submission log',
  PAGE_INTRO: 'Schedule a delivery and follow it in real time.',

  WORDMARK: 'Notifications',
  SIGN_OUT: 'Sign out',
  THEME_TO_DARK: 'Switch to dark mode',
  THEME_TO_LIGHT: 'Switch to light mode',
  THEME_DARK: 'Dark',
  THEME_LIGHT: 'Light',
  LANGUAGE_LABEL: 'Language',
  LANG_ES: 'Español',
  LANG_EN: 'English',
  LANG_ES_SHORT: 'ES',
  LANG_EN_SHORT: 'EN',

  SKIP_LINK: 'Skip to main content',
  ACTIVITY_HEADING: 'Activity',
  REFRESHING: 'Refreshing…',

  STATUS_LABELS: {
    scheduled: 'Scheduled',
    sending: 'Sending',
    delivered: 'Delivered',
    failed: 'Failed',
    undelivered: 'Undelivered',
    cancelled: 'Cancelled',
    unknown: 'Unknown status',
  },
  statusLabel(status) {
    return this.STATUS_LABELS[status] || this.STATUS_LABELS.unknown;
  },

  FILTER_STATUS_ALL: 'All',
  FILTER_LABEL_STATUS: 'Status',
  FILTER_LABEL_FROM: 'From',
  FILTER_LABEL_TO: 'To',
  FILTER_CLEAR_ALL: 'Clear filters',
  FILTERS_REGION: 'Activity filters',
  FILTER_RANGE_ERROR:
    'The "From" date must be earlier than the "To" date',
  resultCount(count) {
    return `${count} ${count === 1 ? 'result' : 'results'}`;
  },
  fromDate(text) {
    return `from ${text}`;
  },
  toDate(text) {
    return `to ${text}`;
  },

  ACTION_SCHEDULE: 'Schedule notification',
  ACTION_CANCEL: 'Cancel',
  cancelAria(title) {
    return `Cancel ${title}`;
  },
  ACTION_KEEP: 'Keep it',
  ACTION_CONFIRM: 'Confirm',
  ACTION_PROCESSING: 'Processing…',
  ACTION_RETRY: 'Retry',
  ACTION_RETRY_NOW: 'Retry now',

  CANCEL_ROW_NOTICE: 'Notification cancelled',
  FALLBACK_NOTIFICATION_TITLE: 'Notification',

  EMPTY_STATE_HEADING: 'No notifications yet',
  EMPTY_STATE_BODY:
    'When you schedule a delivery, it will appear here with its status and local time.',
  EMPTY_STATE_CTA: 'Schedule a notification',
  FILTERED_EMPTY_HEADING: 'No matching notifications',
  FILTERED_EMPTY_BODY: 'Try another status or date range.',
  FILTERED_EMPTY_CTA: 'Clear filters',

  LIST_ERROR_HEADING: 'We couldn’t load notifications.',
  LIST_ERROR_BODY:
    'Check your connection and try again. Your filters are kept.',

  DETAILS_LABEL: 'Technical details',
  DETAILS_STATUS: 'Status',
  DETAILS_CHANNEL: 'Channel',
  DETAILS_ERROR_CODE: 'Error code',
  DETAILS_ATTEMPTS: 'Attempts',
  DETAILS_DELIVERED: 'Delivered',
  DETAILS_ID: 'Identifier',
  DETAILS_ERROR: 'Reason',
  CARD_SCHEDULED: 'Scheduled for',
  CARD_DELIVERED: 'Delivered at',
  PAGINATION_LABEL: 'Activity pagination',
  PAGINATION_PREV: 'Previous page',
  PAGINATION_NEXT: 'Next page',
  PAGINATION_STATUS(page, pageCount, start, end, total) {
    return `Page ${page} of ${pageCount} · ${start}–${end} of ${total}`;
  },
  PAGINATION_PAGE(number) {
    return `Page ${number}`;
  },
  LOADING_NOTIFICATIONS: 'Loading notifications…',
  TOAST_DELIVERED: 'Notification delivered',

  OFFLINE_BANNER: 'You’re offline. Your notifications are still visible.',
  OFFLINE_RECONNECTING:
    'Reconnecting… Changes will update when you reconnect.',
  OFFLINE_RECOVERED: 'Live updates resumed.',
  OFFLINE_RETRY: 'Retry now',

  CONNECTION_LABELS: {
    connecting: 'Connecting…',
    connected: 'Live',
    reconnecting: 'Reconnecting…',
    disconnected: 'Offline',
  },
  CONNECTION_DETAILS: {
    connecting: 'Establishing the real-time connection.',
    connected: 'Updates are active.',
    reconnecting:
      'The connection dropped. Trying to reconnect automatically.',
    disconnected:
      'Live updates are stopped. Your notifications are still visible.',
  },
  CONNECTION_PANEL_LABEL: 'Real-time connection details',
  CONNECTION_LAST_UPDATE: 'Last update',
  connectionRetryCount(count) {
    return `${count} reconnection ${count === 1 ? 'attempt' : 'attempts'}`;
  },

  CONFIG_ERROR_HEADING: 'We couldn’t start the application',
  CONFIG_ERROR_BODY:
    'The application is not configured correctly. Contact whoever administers it.',
  CONFIG_ERROR_DETAILS_LABEL: 'Technical details',

  SESSION_EXPIRED: 'Your session expired. Sign in again to continue.',

  DIALOG_CANCEL_TITLE: 'Cancel this notification?',
  dialogCancelDescription(notification) {
    return `“${notification.title}” will be cancelled. This action can’t be undone.`;
  },

  ANNOUNCE_DELIVERED(title) {
    return `“${title}” delivered.`;
  },
  ANNOUNCE_CANCELLED(title) {
    return `“${title}” cancelled.`;
  },
  ANNOUNCE_RECONNECTED: 'Live updates resumed.',
  ANNOUNCE_ERROR_SCHEDULE:
    'The notification couldn’t be scheduled. Your draft is still here; try again.',
  ANNOUNCE_ERROR_LIST:
    'We couldn’t load notifications. Check your connection and try again.',
  ANNOUNCE_ERROR_CANCEL_DELIVERED:
    'This notification was already delivered and can’t be cancelled.',
  ANNOUNCE_ERROR_CANCEL:
    'The notification couldn’t be cancelled. Try again.',

  TIMEZONE_HINT: 'your local time',
  PLACEHOLDER_NO_DELIVERED: 'Not delivered',
  PLACEHOLDER_NO_ATTEMPTS: 'No attempts',
  PLACEHOLDER_NO_METADATA: 'Not available',
  placeholder(kind) {
    if (kind === 'deliveredAt' || kind === 'delivered') {
      return this.PLACEHOLDER_NO_DELIVERED;
    }
    if (kind === 'attempts') return this.PLACEHOLDER_NO_ATTEMPTS;
    return this.PLACEHOLDER_NO_METADATA;
  },

  SCHEDULE_HEADING: 'Schedule a notification',
  SCHEDULE_TITLE_LABEL: 'Title',
  SCHEDULE_BODY_LABEL: 'Body',
  SCHEDULE_AT_LABEL: 'Schedule at (local)',
  SCHEDULE_CHANNEL_LABEL: 'Delivery channel',
  CHANNEL_WEBSOCKET: 'Live dashboard',
  CHANNEL_EMAIL: 'Email',
  CHANNEL_WEBPUSH: 'Push notification',
  channelLabel(channel) {
    if (channel === 'email') return this.CHANNEL_EMAIL;
    if (channel === 'webpush') return this.CHANNEL_WEBPUSH;
    return this.CHANNEL_WEBSOCKET;
  },
  DELIVERY_PREFERENCES_HEADING: 'External channels',
  DELIVERY_PREFERENCES_INTRO:
    'Turn on email or push to receive alerts even when the dashboard is closed.',
  DELIVERY_EMAIL_LABEL: 'Verified email',
  DELIVERY_EMAIL_ENABLE: 'Enable email',
  DELIVERY_EMAIL_DISABLE: 'Disable email',
  DELIVERY_PUSH_ENABLE: 'Enable push',
  DELIVERY_PUSH_DISABLE: 'Disable push',
  DELIVERY_ACTIVE_DESTINATION: 'Active destination',
  DELIVERY_NONE: 'No active destination',
  DELIVERY_UPDATING: 'Updating…',
  DELIVERY_CHANNEL_NOT_ACTIVE: 'This channel is not active in this deployment.',
  DELIVERY_CONSENT_REQUIRED: 'You need an active destination to schedule on this channel.',
  DELIVERY_ERROR: 'The destination could not be updated. Try again.',
  DELIVERY_PUSH_UNSUPPORTED: 'This browser does not support push notifications.',
  DELIVERY_PUSH_DENIED: 'Notification permission was denied.',
  DELIVERY_EMAIL_UNVERIFIED: 'Verify your email before enabling this channel.',
  SCHEDULE_SUBMIT: 'Schedule',
  SCHEDULE_SUBMITTING: 'Scheduling…',
  SCHEDULE_LIVE_HINT:
    'Delivery is live: the dashboard must stay open to receive the notification.',
  scheduleSuccess(title) {
    return `Notification scheduled for ${title}`;
  },
  VALIDATION_REQUIRED: 'Title and body are required',
  validationTitleLength(max) {
    return `Title must be between 1 and ${max} characters`;
  },
  VALIDATION_TIME_REQUIRED: 'Scheduled time is required',
  VALIDATION_TIME_FUTURE: 'Scheduled time must be in the future',

  USER_BAR_EMAIL_PLACEHOLDER: 'Account',
};

export const CATALOGUES = { es, en };

export const DEFAULT_LOCALE = 'es';

export function statusLabel(status) {
  return CATALOGUES[DEFAULT_LOCALE].statusLabel(status);
}
