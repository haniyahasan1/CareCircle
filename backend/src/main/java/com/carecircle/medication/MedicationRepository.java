package com.carecircle.medication;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MedicationRepository extends JpaRepository<Medication, Long> {

    List<Medication> findByCircleIdAndActiveTrueOrderByNameAsc(Long circleId);

    /**
     * Looks the medication up <em>within</em> a circle. An admin of circle 1 asking for
     * /api/circles/1/medications/99, where 99 belongs to circle 2, gets "not found".
     */
    Optional<Medication> findByIdAndCircleId(Long id, Long circleId);
}
