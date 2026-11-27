package com.pedidos.api_pedidos.domain.entity;

import com.pedidos.api_pedidos.domain.enums.OrderStatus;
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

@Entity
@Table(name = "orders", indexes = {
        @Index(name = "idx_orders_created_at", columnList = "created_at"),
        @Index(name = "idx_orders_tab_id", columnList = "tab_id"),
        @Index(name = "idx_orders_delivered_created_at", columnList = "delivered, created_at")
})
public class OrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "client_request_id", unique = true, length = 64)
    private String clientRequestId;

    @ManyToOne
    @JoinColumn(name = "tab_id", nullable = false)
    private TabEntity tab;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status = OrderStatus.RECEIVED;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "status_updated_at", nullable = false)
    private Instant statusUpdatedAt;

    @Column(nullable = false, columnDefinition = "boolean default false")
    private Boolean delivered = false;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    public OrderEntity() {}

    public OrderEntity(TabEntity tab) {
        this.tab = tab;
        this.status = OrderStatus.RECEIVED;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getClientRequestId() { return clientRequestId; }
    public void setClientRequestId(String clientRequestId) { this.clientRequestId = clientRequestId; }

    public TabEntity getTab() { return tab; }
    public void setTab(TabEntity tab) { this.tab = tab; }

    public OrderStatus getStatus() { return status; }
    public void setStatus(OrderStatus status) { this.status = status; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getStatusUpdatedAt() { return statusUpdatedAt; }
    public void setStatusUpdatedAt(Instant statusUpdatedAt) { this.statusUpdatedAt = statusUpdatedAt; }
    public Boolean getDelivered() { return delivered != null && delivered; }
    public void setDelivered(Boolean delivered) { this.delivered = delivered; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public void setDeliveredAt(Instant deliveredAt) { this.deliveredAt = deliveredAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(Instant cancelledAt) { this.cancelledAt = cancelledAt; }
}
