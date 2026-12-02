package com.credi.credit.application;

import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Thread-safe in-memory cache of computed customer credit exposure snapshots keyed by
 * customer, active condition version, and evaluation calendar date.
 */
@Component
public class ClientExposureCache {

    private static final int MAX_CACHE_ENTRIES = 10_000;

    private final Map<CacheKey, ClientBalanceService.ClientExposureSnapshot> entries = new ConcurrentHashMap<>();
    private final AtomicLong generation = new AtomicLong();

    /**
     * Constructs an empty customer exposure cache.
     */
    public ClientExposureCache() {
    }

    /**
     * Returns a cached exposure snapshot if present for the exact customer, condition, and date.
     *
     * @param clientId customer UUID
     * @param conditionId active credit condition UUID
     * @param evaluationDate Lima evaluation date
     * @return cached snapshot or {@code null} on cache miss
     */
    public ClientBalanceService.ClientExposureSnapshot get(
            UUID clientId,
            UUID conditionId,
            LocalDate evaluationDate) {
        if (clientId == null || conditionId == null || evaluationDate == null) {
            return null;
        }
        return entries.get(new CacheKey(clientId, conditionId, evaluationDate));
    }

    /**
     * Stores a freshly computed exposure snapshot in the cache.
     *
     * @param clientId customer UUID
     * @param conditionId active credit condition UUID
     * @param evaluationDate Lima evaluation date
     * @param snapshot computed exposure snapshot
     */
    public void put(
            UUID clientId,
            UUID conditionId,
            LocalDate evaluationDate,
            ClientBalanceService.ClientExposureSnapshot snapshot) {
        if (clientId == null || conditionId == null || evaluationDate == null || snapshot == null) {
            return;
        }
        if (entries.size() >= MAX_CACHE_ENTRIES) {
            entries.clear();
        }
        entries.put(new CacheKey(clientId, conditionId, evaluationDate), snapshot);
    }

    /**
     * Returns the cache generation, which changes every time the whole cache is cleared.
     *
     * @return current generation counter
     */
    public long generation() {
        return generation.get();
    }

    /**
     * Stores a snapshot only if the cache was not cleared since {@code expectedGeneration} was read,
     * so a computation that started before a full data restore never repopulates stale values.
     *
     * @param clientId customer UUID
     * @param conditionId active credit condition UUID
     * @param evaluationDate Lima evaluation date
     * @param snapshot computed exposure snapshot
     * @param expectedGeneration generation read before computing the snapshot
     */
    public void put(
            UUID clientId,
            UUID conditionId,
            LocalDate evaluationDate,
            ClientBalanceService.ClientExposureSnapshot snapshot,
            long expectedGeneration) {
        if (generation.get() != expectedGeneration) {
            return;
        }
        put(clientId, conditionId, evaluationDate, snapshot);
        if (generation.get() != expectedGeneration && clientId != null && conditionId != null
                && evaluationDate != null) {
            entries.remove(new CacheKey(clientId, conditionId, evaluationDate), snapshot);
        }
    }

    /**
     * Evicts all cached snapshots for a customer immediately and, when inside an active
     * Spring transaction, again after commit so concurrent readers never observe stale data.
     *
     * @param clientId customer UUID to invalidate
     */
    public void evict(UUID clientId) {
        if (clientId == null) {
            return;
        }
        removeClientEntries(clientId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    removeClientEntries(clientId);
                }
            });
        }
    }

    /**
     * Clears all cached exposure snapshots.
     */
    public void clear() {
        generation.incrementAndGet();
        entries.clear();
    }

    private void removeClientEntries(UUID clientId) {
        entries.keySet().removeIf(key -> Objects.equals(key.clientId(), clientId));
    }

    private record CacheKey(UUID clientId, UUID conditionId, LocalDate evaluationDate) {
    }
}
