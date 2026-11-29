package com.notifications.concurrency;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Per-notification lock that serializes cancel against the push write
 * (research decision 2). Entries are retained for the process lifetime;
 * valid only for the single-instance deployment.
 */
public class NotificationLockRegistry {

    private final ConcurrentHashMap<UUID, ReentrantLock> locks = new ConcurrentHashMap<>();

    /** Acquire the lock for a notification; blocks until available. */
    public ReentrantLock lock(UUID id) {
        ReentrantLock lock = locks.computeIfAbsent(id, k -> new ReentrantLock());
        lock.lock();
        return lock;
    }

    /** Release the lock held by the current thread for a notification. */
    public void unlock(UUID id) {
        ReentrantLock lock = locks.get(id);
        if (lock != null) {
            lock.unlock();
        }
    }
}
