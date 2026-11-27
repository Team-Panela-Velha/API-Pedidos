package com.pedidos.api_pedidos.domain.entity;

import com.pedidos.api_pedidos.domain.enums.TabStatus;
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "tab", indexes = {
        @Index(name = "idx_tab_closed_at", columnList = "closed_at"),
        @Index(name = "idx_tab_opened_at", columnList = "opened_at")
})
public class TabEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "total_value", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalValue;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(name = "service_fee_rate", nullable = false, precision = 5, scale = 4)
    private BigDecimal serviceFeeRate = new BigDecimal("0.0500");

    @Column(name = "service_fee_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal serviceFeeAmount = BigDecimal.ZERO;

    @Column(name = "discount_base", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountBase = BigDecimal.ZERO;

    @Column(name = "discount_rate", nullable = false, precision = 5, scale = 4)
    private BigDecimal discountRate = BigDecimal.ZERO;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TabStatus status = TabStatus.OPEN;

    @CreationTimestamp
    @Column(name = "opened_at", nullable = false, updatable = false)
    private Instant openedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @ManyToOne
    @JoinColumn(name = "closed_by_id")
    private UserEntity closedBy;

    @Column(nullable = false)
    private Boolean closed = false;

    @ManyToOne
    @JoinColumn(name = "table_id")
    private TableEntity table;

    public TabEntity() {}

    public TabEntity(BigDecimal totalValue, TableEntity table) {
        this.totalValue = totalValue == null ? BigDecimal.ZERO : totalValue;
        this.subtotal = this.totalValue;
        this.discountBase = this.totalValue;
        this.table = table;
        this.closed = false;
        this.status = TabStatus.OPEN;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public BigDecimal getTotalValue() { return totalValue; }
    public void setTotalValue(BigDecimal totalValue) { this.totalValue = totalValue; }

    public BigDecimal getSubtotal() { return subtotal; }
    public void setSubtotal(BigDecimal subtotal) { this.subtotal = subtotal; }
    public BigDecimal getServiceFeeRate() { return serviceFeeRate; }
    public void setServiceFeeRate(BigDecimal serviceFeeRate) { this.serviceFeeRate = serviceFeeRate; }
    public BigDecimal getServiceFeeAmount() { return serviceFeeAmount; }
    public void setServiceFeeAmount(BigDecimal serviceFeeAmount) { this.serviceFeeAmount = serviceFeeAmount; }
    public BigDecimal getDiscountBase() { return discountBase; }
    public void setDiscountBase(BigDecimal discountBase) { this.discountBase = discountBase; }
    public BigDecimal getDiscountRate() { return discountRate; }
    public void setDiscountRate(BigDecimal discountRate) { this.discountRate = discountRate; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }

    public TabStatus getStatus() { return status; }
    public void setStatus(TabStatus status) { this.status = status; }

    public Instant getOpenedAt() { return openedAt; }
    public void setOpenedAt(Instant openedAt) { this.openedAt = openedAt; }

    public Instant getCreatedAt() { return createdAt; }

    public Instant getClosedAt() { return closedAt; }
    public void setClosedAt(Instant closedAt) { this.closedAt = closedAt; }

    public UserEntity getClosedBy() { return closedBy; }
    public void setClosedBy(UserEntity closedBy) { this.closedBy = closedBy; }

    public Boolean getClosed() { return closed; }
    public void setClosed(Boolean closed) { this.closed = closed; }

    public TableEntity getTable() { return table; }
    public void setTable(TableEntity table) { this.table = table; }
}
