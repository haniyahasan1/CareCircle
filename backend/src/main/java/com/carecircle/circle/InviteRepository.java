package com.carecircle.circle;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface InviteRepository extends JpaRepository<Invite, Long> {

    Optional<Invite> findByTokenHash(String tokenHash);

    @Query("select i from Invite i where i.circle.id = :circleId and i.acceptedAt is null and i.expiresAt > :now "
            + "order by i.createdAt desc")
    List<Invite> findPending(Long circleId, Instant now);
}
