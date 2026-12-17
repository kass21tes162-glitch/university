
package com.bahrdar_university.incident_reporting_system.business.repository;

import com.bahrdar_university.incident_reporting_system.business.entity.IncidentUpdate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface IncidentUpdateRepository extends JpaRepository<IncidentUpdate, Long> {

    List<IncidentUpdate> findByIncidentIdOrderByCreatedAtAscIdAsc(Long incidentId);

    List<IncidentUpdate> findByIncidentIdAndVisibleToReporterTrueOrderByCreatedAtAscIdAsc(Long incidentId);

    @Query("""
            select u from IncidentUpdate u
            join fetch u.incident
            left join fetch u.updatedBy
            order by u.createdAt desc, u.id desc
            """)
    List<IncidentUpdate> findAllWithDetails();
}
