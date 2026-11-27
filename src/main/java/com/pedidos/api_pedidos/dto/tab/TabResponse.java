package com.pedidos.api_pedidos.dto.tab;

import java.math.BigDecimal;
import java.time.Instant;

public class TabResponse {

    private Long id;
    private BigDecimal totalValue;
    private BigDecimal subtotal;
    private BigDecimal serviceFeeRate;
    private BigDecimal serviceFeeAmount;
    private BigDecimal discountBase;
    private BigDecimal discountRate;
    private BigDecimal discountAmount;
    private Boolean closed;
    private Long tableId;
    private String tableCode;
    private Integer tableNumber;
    private Instant openedAt;
    private Instant createdAt;

    public TabResponse(Long id, BigDecimal totalValue, Boolean closed, Long tableId, String tableCode, Instant openedAt) {
        this(id, totalValue, closed, tableId, tableCode, openedAt, null);
    }

    public TabResponse(Long id, BigDecimal totalValue, Boolean closed, Long tableId, String tableCode,
                       Instant openedAt, Instant createdAt) {
        this(id, totalValue, closed, tableId, tableCode, openedAt, createdAt,
                totalValue, BigDecimal.ZERO, BigDecimal.ZERO, totalValue, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    public TabResponse(Long id, BigDecimal totalValue, Boolean closed, Long tableId, String tableCode,
                       Instant openedAt, Instant createdAt, BigDecimal subtotal, BigDecimal serviceFeeRate,
                       BigDecimal serviceFeeAmount, BigDecimal discountBase, BigDecimal discountRate,
                       BigDecimal discountAmount) {
        this.id = id;
        this.totalValue = totalValue;
        this.subtotal = subtotal;
        this.serviceFeeRate = serviceFeeRate;
        this.serviceFeeAmount = serviceFeeAmount;
        this.discountBase = discountBase;
        this.discountRate = discountRate;
        this.discountAmount = discountAmount;
        this.closed = closed;
        this.tableId = tableId;
        this.tableCode = tableCode;
        this.openedAt = openedAt;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public BigDecimal getTotalValue() { return totalValue; }
    public BigDecimal getSubtotal() { return subtotal; }
    public BigDecimal getServiceFeeRate() { return serviceFeeRate; }
    public BigDecimal getServiceFeeAmount() { return serviceFeeAmount; }
    public BigDecimal getDiscountBase() { return discountBase; }
    public BigDecimal getDiscountRate() { return discountRate; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public Boolean getClosed() { return closed; }
    public Long getTableId() { return tableId; }
    public String getTableCode() { return tableCode; }
    public Integer getTableNumber() { return tableNumber; }
    public void setTableNumber(Integer tableNumber) { this.tableNumber = tableNumber; }
    public Instant getOpenedAt() { return openedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
