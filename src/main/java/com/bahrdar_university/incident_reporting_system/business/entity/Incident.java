package com.bahrdar_university.incident_reporting_system.business.entity;

import com.bahrdar_university.incident_reporting_system.business.enums.IncidentStatus;
import com.bahrdar_university.incident_reporting_system.business.enums.Priority;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
@AllArgsConstructor
@NoArgsConstructor
@Setter
@Getter
@Entity
@Table(name = "incidents")
public class Incident {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)// objects
    @Column(name = "incident_id")
    private Long id;

    @Column(name = "public_id", nullable = false, unique = true, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reporter_id", updatable = false)
    private User reporter;

    @Column(name = "is_anonymous", nullable = false)
    private boolean anonymous = false;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private IncidentCategory category;

    @Column(nullable = false, length = 200)
    private String location;

    @Column
    private Double latitude;

    @Column
    private Double longitude;

    @Column(name = "incident_datetime", nullable = false)
    private LocalDateTime incidentDatetime;

    @Column(nullable = false, length = 5000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Priority priority = Priority.MEDIUM;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IncidentStatus status = IncidentStatus.SUBMITTED;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_officer_id")
    private User assignedOfficer;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "exported_at")
    private LocalDateTime exportedAt;

    @Column(name = "sla_breach_notified_at")
    private LocalDateTime slaBreachNotifiedAt;

    @Column(name = "sla_escalation_notified_at")
    private LocalDateTime slaEscalationNotifiedAt;

    @Version
    @Column(nullable = false)
    private long version;

    @OneToMany(mappedBy = "incident", fetch = FetchType.LAZY)
    private List<IncidentImage> images = new ArrayList<>();

    @OneToMany(mappedBy = "incident", fetch = FetchType.LAZY)
    private List<IncidentAssignment> assignments = new ArrayList<>();

    @OneToMany(mappedBy = "incident", fetch = FetchType.LAZY)
    private List<IncidentUpdate> updates = new ArrayList<>();

    @OneToMany(mappedBy = "incident", fetch = FetchType.LAZY)
    private List<IncidentComment> comments = new ArrayList<>();

    @OneToMany(mappedBy = "incident", fetch = FetchType.LAZY)
    private List<EvidenceNote> evidenceNotes = new ArrayList<>();

    @OneToMany(mappedBy = "incident", fetch = FetchType.LAZY)
    private List<IncidentEscalation> escalations = new ArrayList<>();

    @OneToMany(mappedBy = "incident", fetch = FetchType.LAZY)
    private List<IncidentWitness> witnesses = new ArrayList<>();

    @PrePersist
    void onCreate() {
        if (publicId == null) {
            publicId = UUID.randomUUID();
        }
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }
    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public String getReference() {
        return reference(id);
    }

    public boolean isExported() {
        return exportedAt != null;
    }

    public static String reference(Long id) {
        return id == null ? "INC-NEW" : String.format("INC-%06d", id);
    }
}
