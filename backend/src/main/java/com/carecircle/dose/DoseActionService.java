package com.carecircle.dose;

import com.carecircle.dose.DoseDtos.DoseResponse;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

/**
 * Giving and skipping doses, with double-dose protection.
 *
 * <h2>What happens when 100 people tap "Mark as given" at once</h2>
 * All 100 read the dose (PENDING, version 0) and try
 * {@code UPDATE ... SET status='GIVEN', version=1 WHERE id=42 AND version=0}.
 * Postgres lets one UPDATE lock the row; the other 99 wait. When the first commits, the 99 find
 * the row now has version 1, their WHERE matches nothing, and Hibernate throws
 * {@link OptimisticLockingFailureException}. Requests that arrive later read status GIVEN
 * and are refused before even trying. Either way the answer is 409 with who and when.
 *
 * <h2>Why a separate class wraps the transaction</h2>
 * The losing transaction is rolled back, so the "who gave it?" lookup must run in a NEW
 * transaction, after the failed one has ended. {@code @Transactional} works through a Spring
 * proxy around the bean, so the try/catch has to sit outside that bean: here.
 */
@Service
public class DoseActionService {

    private final DoseTransactions transactions;

    public DoseActionService(DoseTransactions transactions) {
        this.transactions = transactions;
    }

    public DoseResponse administer(Long userId, Long doseId, String idempotencyKey) {
        try {
            return transactions.administer(userId, doseId, idempotencyKey);
        } catch (OptimisticLockingFailureException lostTheRace) {
            throw transactions.conflictFor(doseId);
        }
    }

    public DoseResponse skip(Long userId, Long doseId, String reason, String idempotencyKey) {
        try {
            return transactions.skip(userId, doseId, reason, idempotencyKey);
        } catch (OptimisticLockingFailureException lostTheRace) {
            throw transactions.conflictFor(doseId);
        }
    }
}
