package com.notifications.delivery;

/**
 * Outcome of one provider attempt. {@code accepted} means the provider took
 * responsibility for the message; {@code permanent} means retrying cannot help.
 * {@code errorCode} is a stable, user-safe code from data-model.md.
 */
public record ExternalDeliveryResult(
    boolean accepted,
    boolean permanent,
    String providerMessageId,
    String errorCode,
    String message
) {

    public static ExternalDeliveryResult accepted(String providerMessageId) {
        return new ExternalDeliveryResult(true, false, providerMessageId, null, null);
    }

    public static ExternalDeliveryResult transientFailure(String errorCode, String message) {
        return new ExternalDeliveryResult(false, false, null, errorCode, message);
    }

    public static ExternalDeliveryResult permanentFailure(String errorCode, String message) {
        return new ExternalDeliveryResult(false, true, null, errorCode, message);
    }
}
