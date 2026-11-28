package com.pedidos.api_pedidos.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.pedidos.api_pedidos.domain.enums.OrderStatus;
import com.pedidos.api_pedidos.dto.extra.ExtraResponse;
import com.pedidos.api_pedidos.dto.order_item.OrderItemResponse;

class OrderItemLineTotalTests {

    private static ExtraResponse extra(String price, int quantity) {
        return new ExtraResponse(1L, "Extra", new BigDecimal(price), (short) quantity,
                null, null, null, null, null, null);
    }

    @Test
    void lineTotalIncludesExtrasTimesItemQuantity() {
        // 7 x 49.90 + (3 x 3.00) x 7 = 349.30 + 63.00
        OrderItemResponse item = new OrderItemResponse(1L, 2L, "Poke", null, 3L, (short) 7, null,
                new BigDecimal("49.90"), OrderStatus.RECEIVED, List.of(extra("3.00", 3)));

        assertEquals(new BigDecimal("412.30"), item.getLineTotal());
    }

    @Test
    void lineTotalWithoutExtrasIsUnitPriceTimesQuantity() {
        OrderItemResponse item = new OrderItemResponse(1L, 2L, "Poke", null, 3L, (short) 2, null,
                new BigDecimal("10.50"), OrderStatus.RECEIVED, null);

        assertEquals(new BigDecimal("21.00"), item.getLineTotal());
    }
}
