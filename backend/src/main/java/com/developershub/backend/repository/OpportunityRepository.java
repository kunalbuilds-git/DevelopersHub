package com.developershub.backend.repository;

import com.developershub.backend.entity.Opportunity;
import com.developershub.backend.entity.OpportunityStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface OpportunityRepository extends JpaRepository<Opportunity, Long>, JpaSpecificationExecutor<Opportunity> {

    Optional<Opportunity> findByIdAndStatus(Long id, OpportunityStatus status);

    /**
     * Counts opportunities with the same title and organisation and no
     * deadline.
     *
     * <p>Title and organisation are compared without regard to case, because
     * the same event is often written differently in two places.
     */
    @Query("""
            SELECT COUNT(o) FROM Opportunity o
            WHERE LOWER(o.title) = LOWER(:title)
              AND LOWER(o.organization) = LOWER(:organization)
              AND o.deadline IS NULL
            """)
    long countSameWithoutDeadline(@Param("title") String title,
                                   @Param("organization") String organization);

    /**
     * Counts opportunities with the same title, organisation and deadline.
     */
    @Query("""
            SELECT COUNT(o) FROM Opportunity o
            WHERE LOWER(o.title) = LOWER(:title)
              AND LOWER(o.organization) = LOWER(:organization)
              AND o.deadline = :deadline
            """)
    long countSameWithDeadline(@Param("title") String title,
                                @Param("organization") String organization,
                                @Param("deadline") LocalDateTime deadline);
}
