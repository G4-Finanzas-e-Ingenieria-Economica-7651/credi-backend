package com.credi.store.application.dto;

import java.util.List;

/**
 * Tabbed store listing payload returning filtered stores and global active/inactive totals.
 *
 * @param items matching store summary entries
 * @param activeCount total count of active stores across the platform
 * @param inactiveCount total count of deactivated stores across the platform
 */
public record StoreListResponse(
        List<StoreSummaryResponse> items,
        long activeCount,
        long inactiveCount) {
}
