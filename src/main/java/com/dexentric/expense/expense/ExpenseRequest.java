package com.dexentric.expense.expense;

import com.dexentric.expense.user.Role;
import com.dexentric.expense.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** Maps to the "expense_requests" table. Never returned from a controller; use a DTO. */
@Entity
@Table(name = "expense_requests")
@Getter
@Setter
@NoArgsConstructor
public class ExpenseRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // LAZY: the employee row is only loaded when code asks for it.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private User employee;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    // NUMERIC(14,2) in the database. BigDecimal keeps exact money values, unlike double.
    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    // CHAR(3) in the database, e.g. "USD". The JdbcTypeCode tells Hibernate to match that type.
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, length = 50)
    private String category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ExpenseStatus status;

    // Which approver level must decide this request. Set by the service, not the client.
    @Enumerated(EnumType.STRING)
    @Column(name = "required_approver_role", nullable = false, length = 30)
    private Role requiredApproverRole;

    // Empty until someone decides the request, so this column is nullable.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private User decidedBy;

    @Column(name = "decision_comment", columnDefinition = "TEXT")
    private String decisionComment;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    // Optimistic locking: Hibernate adds 1 on each update and fails the save if the row changed meanwhile.
    @Version
    private Long version;

    // Client-supplied retry key (Idempotency-Key header). Null when the client sent none.
    @Column(name = "idempotency_key", length = 100)
    private String idempotencyKey;

    // SHA-256 of the normalised request. Lets a retry with the same key be told apart from a different request.
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "request_hash", length = 64)
    private String requestHash;
}
