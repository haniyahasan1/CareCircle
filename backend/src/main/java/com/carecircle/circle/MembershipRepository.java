package com.carecircle.circle;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface MembershipRepository extends JpaRepository<Membership, Long> {

    /** Derived query: Spring Data reads the name as "WHERE circle.id = ? AND user.id = ?". */
    Optional<Membership> findByCircleIdAndUserId(Long circleId, Long userId);

    boolean existsByCircleIdAndUserEmail(Long circleId, String normalizedEmail);

    long countByCircleIdAndRole(Long circleId, Role role);

    /**
     * "join fetch" loads each membership's circle in the same SQL query. Without it, reading
     * m.getCircle().getRecipientName() for 10 memberships would run 10 extra queries
     * (the classic "N+1 queries" problem).
     */
    @Query("select m from Membership m join fetch m.circle where m.user.id = :userId order by m.circle.recipientName")
    List<Membership> findAllForUserWithCircle(Long userId);

    @Query("select m from Membership m join fetch m.user where m.circle.id = :circleId")
    List<Membership> findAllInCircleWithUser(Long circleId);

    /** Members in the escalation chain, first-contacted first. */
    @Query("select m from Membership m where m.circle.id = :circleId and m.escalationOrder is not null "
            + "order by m.escalationOrder")
    List<Membership> findEscalationChain(Long circleId);

    /** The chain with each person's user (name, phone) loaded in the same query. */
    @Query("select m from Membership m join fetch m.user where m.circle.id = :circleId "
            + "and m.escalationOrder is not null order by m.escalationOrder")
    List<Membership> findEscalationChainWithUser(Long circleId);

    @Query("select coalesce(max(m.escalationOrder), 0) from Membership m where m.circle.id = :circleId")
    int findMaxEscalationOrder(Long circleId);
}
