package com.bahrdar_university.incident_reporting_system.business.repository;

import com.bahrdar_university.incident_reporting_system.business.entity.IncidentAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface IncidentAssignmentRepository extends JpaRepository<IncidentAssignment, Long> {

    List<IncidentAssignment> findByIncidentIdOrderByAssignedAtDescIdDesc(Long incidentId);

    @Query("""
            select a from IncidentAssignment a
            join fetch a.incident
            join fetch a.officer
            join fetch a.assignedBy
            order by a.assignedAt desc, a.id desc
            """)
    List<IncidentAssignment> findAllWithDetails();
}
