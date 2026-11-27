package com.carecircle.note;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.time.Instant;
import java.util.List;

/** Save and read only: no update or delete methods exist. */
interface NoteRepository extends Repository<Note, Long> {

    Note save(Note note);

    @Query("select n from Note n join fetch n.author where n.circleId = :circleId "
            + "and n.createdAt >= :from and n.createdAt < :to order by n.createdAt, n.id")
    List<Note> findBetween(Long circleId, Instant from, Instant to);
}
