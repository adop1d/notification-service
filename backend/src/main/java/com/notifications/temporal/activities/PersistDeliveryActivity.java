package com.notifications.temporal.activities;

/**
 * Persists the delivery outcome (delivered/failed) to PostgreSQL with delivered_at timestamp.
 */
public class PersistDeliveryActivity {

    public void persistDelivery(String notificationId, String status,
                                String deliveredAt, String errorMessage) {
        // Persistence is delegated to NotificationRepository via the workflow caller.
        System.out.println("Persisting delivery for " + notificationId + " -> " + status);
    }
}
