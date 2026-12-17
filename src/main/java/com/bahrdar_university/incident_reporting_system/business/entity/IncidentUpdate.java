package com.bahrdar_university.incident_reporting_system.business.entity;

import com.bahrdar_university.incident_reporting_system.business.enums.IncidentStatus;
import com.bahrdar_university.incident_reporting_system.business.enums.UpdateType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity
@Table(name = "incident_updates")
public class IncidentUpdate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "update_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false, updatable = false)
    private Incident incident;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "updated_by", updatable = false)
    private User updatedBy;

    @Enumerated(EnumType.STRING)//በትክክለኛ ስማቸው (ለምሳሌ፦ "PENDING", "APPROVED", "REJECTED") በዳታቤዙ ውስጥ ያስቀምጣል።
    @Column(name = "update_type", nullable = false, length = 20)
    private UpdateType updateType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IncidentStatus status;
    @Column(name = "update_note", nullable = false, length = 2100)
    private String updateNote;

    @Column(name = "is_public", nullable = false)
    private boolean visibleToReporter;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
    }

    /** Convenience constructor — id and createdAt are auto-set by JPA. */
    public IncidentUpdate(Incident incident, User updatedBy, UpdateType updateType,
                          IncidentStatus status, String updateNote, boolean visibleToReporter) {
        this.incident = incident;
        this.updatedBy = updatedBy;
        this.updateType = updateType;
        this.status = status;
        this.updateNote = updateNote;
        this.visibleToReporter = visibleToReporter;
    }
}
