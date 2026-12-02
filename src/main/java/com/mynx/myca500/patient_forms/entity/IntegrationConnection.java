package com.mynx.myca500.patient_forms.entity;

import com.mynx.myca500.patient_forms.enums.IntegrationCategory;
import com.mynx.myca500.patient_forms.enums.IntegrationProduct;
import com.mynx.myca500.patient_forms.enums.IntegrationStatus;
import com.mynx.myca500.patient_forms.enums.LoginEntryMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;


@Entity
@Table(name = "integration_connections")
@Getter
@Setter
@NoArgsConstructor
public class IntegrationConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, updatable = false, length = 20)
    private IntegrationCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "product", nullable = false, updatable = false, length = 30)
    private IntegrationProduct product;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private IntegrationStatus status;

    @Column(name = "practice_name", nullable = false, length = 200)
    private String practiceName;

    @Column(name = "admin_name", nullable = false, length = 200)
    private String adminName;

    @Column(name = "admin_email", nullable = false, length = 320)
    private String adminEmail;

    @Column(name = "admin_phone", nullable = false, length = 25)
    private String adminPhone;

    @Enumerated(EnumType.STRING)
    @Column(name = "login_entry_mode", nullable = false, length = 20)
    private LoginEntryMode loginEntryMode;

    @Column(name = "emr_instance_domain", nullable = false, length = 255)
    private String emrInstanceDomain;

    @Column(name = "user_not_used_confirmed", nullable = false, updatable = false)
    private boolean userNotUsedConfirmed;

    @Column(name = "contract_allows_integrations", nullable = false, updatable = false)
    private boolean contractAllowsIntegrations;

    @Column(name = "baa_version", nullable = false, updatable = false, length = 20)
    private String baaVersion;

    @Column(name = "pro_plan_agreed", nullable = false, updatable = false)
    private boolean proPlanAgreed;

    @Column(name = "submitted_by", nullable = false, updatable = false)
    private UUID submittedBy;

    @Column(name = "submitted_at", nullable = false, updatable = false)
    private Instant submittedAt;

    @Column(name = "submitted_ip", updatable = false, length = 45)
    private String submittedIp;

    @Column(name = "submitted_user_agent", updatable = false, length = 512)
    private String submittedUserAgent;

    @Column(name = "access_token_encrypted")
    private String accessTokenEncrypted;

    @Column(name = "login_entered_at")
    private Instant loginEnteredAt;

    @Column(name = "connected_at")
    private Instant connectedAt;

    @Column(name = "needs_attention", nullable = false)
    private boolean needsAttention;

    @Column(name = "last_checked_at")
    private Instant lastCheckedAt;

    @Column(name = "disconnected_by")
    private UUID disconnectedBy;

    @Column(name = "disconnected_at")
    private Instant disconnectedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version")
    private Long version;

    public boolean isUsable() {
        return status.hasLogin() && accessTokenEncrypted != null && !needsAttention;
    }
}
