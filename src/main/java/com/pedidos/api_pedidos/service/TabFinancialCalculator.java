package com.pedidos.api_pedidos.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Single source of truth for tab pricing. Monetary components use HALF_UP at two decimals. */
public final class TabFinancialCalculator {
    private static final BigDecimal SERVICE_FEE_RATE = new BigDecimal("0.05");
    private static final BigDecimal TEN_PERCENT = new BigDecimal("0.10");
    private static final BigDecimal FIFTEEN_PERCENT = new BigDecimal("0.15");
    private static final BigDecimal TWO_HUNDRED = new BigDecimal("200.00");
    private static final BigDecimal THREE_HUNDRED = new BigDecimal("300.00");
    private static final int MONEY_SCALE = 2;

    public record Breakdown(BigDecimal subtotal, BigDecimal serviceFeeRate, BigDecimal serviceFeeAmount,
                            BigDecimal discountBase, BigDecimal discountRate, BigDecimal discountAmount,
                            BigDecimal totalValue) {}

    public Breakdown calculate(BigDecimal rawSubtotal) {
        BigDecimal subtotal = money(rawSubtotal);
        BigDecimal fee = money(subtotal.multiply(SERVICE_FEE_RATE));
        BigDecimal discountBase = money(subtotal.add(fee));
        BigDecimal discountRate = discountRateFor(discountBase);
        BigDecimal discount = money(discountBase.multiply(discountRate));
        BigDecimal total = money(discountBase.subtract(discount));
        return new Breakdown(subtotal, SERVICE_FEE_RATE, fee, discountBase, discountRate, discount, total);
    }

    public BigDecimal discountRateFor(BigDecimal discountBase) {
        if (discountBase.compareTo(THREE_HUNDRED) >= 0) return FIFTEEN_PERCENT;
        if (discountBase.compareTo(TWO_HUNDRED) >= 0) return TEN_PERCENT;
        return BigDecimal.ZERO.setScale(4);
    }

    private BigDecimal money(BigDecimal value) {
        return value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }
}
