package com.carecircle.audit;

import org.springframework.data.repository.Repository;

import java.util.List;

/**
 * Extends the bare {@link Repository} instead of JpaRepository on purpose: it offers only
 * save and read methods, so there is no delete() for anyone to call by mistake.
 */
public interface AuditEventRepository extends Repository<AuditEvent, Long> {

    AuditEvent save(AuditEvent event);

    List<AuditEvent> findByCircleIdOrderByIdAsc(Long circleId);
}
