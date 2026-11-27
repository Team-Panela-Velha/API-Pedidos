package com.pedidos.api_pedidos.domain.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Check;

import java.time.Instant;
import java.math.BigDecimal;

@Entity
@Check(constraints = "quantity BETWEEN 1 AND 3")
@Table(name = "item_extra", indexes = @Index(name = "idx_item_extra_order_item", columnList = "order_item_id"))
public class ItemExtraEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "order_item_id", nullable = false)
    private OrderItemEntity orderItem;

    @ManyToOne
    @JoinColumn(name = "extra_id", nullable = false)
    private ExtraEntity extra;

    @Column(name = "unit_price_snapshot", precision = 8, scale = 2)
    private BigDecimal unitPriceSnapshot;

    @Column(nullable = false)
    private Short quantity = 1;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    public ItemExtraEntity() {}

    public ItemExtraEntity(OrderItemEntity orderItem, ExtraEntity extra) {
        this(orderItem, extra, (short) 1);
    }

    public ItemExtraEntity(OrderItemEntity orderItem, ExtraEntity extra, Short quantity) {
        this.orderItem = orderItem;
        this.extra = extra;
        this.unitPriceSnapshot = extra.getPrice();
        this.quantity = quantity;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public OrderItemEntity getOrderItem() { return orderItem; }
    public void setOrderItem(OrderItemEntity orderItem) { this.orderItem = orderItem; }

    public ExtraEntity getExtra() { return extra; }
    public void setExtra(ExtraEntity extra) { this.extra = extra; }
    public BigDecimal getUnitPriceSnapshot() { return unitPriceSnapshot; }
    public Short getQuantity() { return quantity; }
    public void setQuantity(Short quantity) { this.quantity = quantity; }

    public Instant getCreatedAt() { return createdAt; }
}
