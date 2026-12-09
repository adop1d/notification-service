/* Maps network/API outcomes to actionable, user-facing Spanish messages.
   Never returns raw server text as the primary message; raw detail stays
   inside the technical disclosure, never secrets. */

const NETWORK_ERROR = 'Network error: unable to reach the server';

const MESSAGES = {
  0: 'No pudimos conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.',
  400:
    'No se pudo completar la operación. Revisa los datos e inténtalo de nuevo.',
  401: 'Tu sesión expiró. Inicia sesión de nuevo para continuar.',
  403: 'No tienes permiso para realizar esta acción.',
  404: 'No se encontró el recurso solicitado.',
  429: 'Has enviado demasiadas solicitudes. Espera un momento e inténtalo de nuevo.',
  500: 'El servidor tiene un problema. Inténtalo de nuevo en unos minutos.',
  503: 'El servicio no está disponible ahora. Inténtalo de nuevo más tarde.',
};

/** Returns an actionable Spanish message for an error outcome.
 *  `error` may be an Error, a string, or the backend error body.
 *  `status` is the HTTP status (0 for network failures).
 */
export function userError(error, status) {
  const backendMessage =
    error && typeof error === 'object' && 'error' in error
      ? String(error.error)
      : error instanceof Error
      ? error.message
      : String(error);

  const statusMessage = MESSAGES[status];
  if (statusMessage) return statusMessage;

  if (status >= 500) return MESSAGES[500];
  if (status >= 400) return MESSAGES[400];
  return MESSAGES[0];
}

/** Returns whether a status code represents a delivered (final) state that
   cannot be cancelled. */
export function isFinalStatus(status) {
  return status === 'delivered' || status === 'cancelled' || status === 'failed';
}
