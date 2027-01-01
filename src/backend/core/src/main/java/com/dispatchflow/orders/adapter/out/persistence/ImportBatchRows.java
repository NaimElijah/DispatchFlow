package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.orders.domain.StoredPreviewRow;
import com.dispatchflow.orders.domain.StoredRejectedRow;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The read queries behind {@link JpaOrdersViews}'s import reads: an import's own columns, its
 * preview rows and its rejected rows, each read on its own, never by loading the aggregate. The rows
 * come back as their stored forms, selected in JPQL, so each is rebuilt through the code its batch
 * rebuilds it with on load (ADR-178 decision 2), one query per list.
 */
interface ImportBatchRows extends Repository<ImportBatch, UUID> {

    /**
     * An import's own columns.
     *
     * @param id the import's UUID
     * @return its columns, or empty when no import has the ID
     */
    @Query("""
            select new com.dispatchflow.orders.adapter.out.persistence.ImportBatchHead(
                b.encoding, b.previewedAt, b.storedVersion, cast(b.state as String), b.stateSince)
            from ImportBatch b where b.id = :id
            """)
    Optional<ImportBatchHead> findBatchWithoutRows(UUID id);

    /**
     * A preview's rows.
     *
     * @param id the import's UUID
     * @return its rows in row order; none once it is confirmed, discarded or expired
     */
    @Query("select r from ImportBatch b join b.rows r where b.id = :id order by index(r)")
    List<StoredPreviewRow> listPreviewRows(UUID id);

    /**
     * A confirmed import's rejected rows.
     *
     * @param id the import's UUID
     * @return its rejected rows in row order; none unless it is confirmed
     */
    @Query("select r from ImportBatch b join b.rejected r where b.id = :id order by index(r)")
    List<StoredRejectedRow> listRejectedRows(UUID id);
}
