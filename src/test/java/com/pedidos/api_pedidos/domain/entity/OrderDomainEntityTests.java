package com.pedidos.api_pedidos.domain.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pedidos.api_pedidos.domain.enums.OrderStatus;

class OrderDomainEntityTests {

    @Test
    @DisplayName("Pedido recém-criado começa recebido e ainda não entregue")
    void newOrderStartsReceivedAndNotDelivered() {
        TabEntity tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));

        OrderEntity order = new OrderEntity(tab);

        assertEquals(OrderStatus.RECEIVED, order.getStatus());
        assertFalse(order.getDelivered());
        assertEquals(tab, order.getTab());
    }

    @Test
    @DisplayName("Item do pedido preserva quantidade, observação e preço unitário histórico")
    void orderItemPreservesItsPurchaseSnapshot() {
        ProductEntity product = new ProductEntity("Poke", new BigDecimal("12.50"), null, null, null);
        OrderEntity order = new OrderEntity(new TabEntity(BigDecimal.ZERO, new TableEntity("A1")));

        OrderItemEntity item = new OrderItemEntity(
                product, order, (short) 2, "Sem cebola", new BigDecimal("12.50"));

        assertEquals(OrderStatus.RECEIVED, item.getStatus());
        assertEquals((short) 2, item.getQuantity());
        assertEquals("Sem cebola", item.getObservation());
        assertEquals(0, new BigDecimal("12.50").compareTo(item.getUnitPriceSnapshot()));
    }

    @Test
    @DisplayName("Adicional do item preserva quantidade e preço no momento da seleção")
    void itemExtraPreservesQuantityAndPriceSnapshot() {
        ExtraEntity extra = new ExtraEntity("Queijo", new BigDecimal("2.00"));
        OrderItemEntity item = new OrderItemEntity(
                null, new OrderEntity(new TabEntity(BigDecimal.ZERO, new TableEntity("A1"))),
                (short) 1, null, new BigDecimal("12.50"));

        ItemExtraEntity itemExtra = new ItemExtraEntity(item, extra, (short) 3);

        assertEquals((short) 3, itemExtra.getQuantity());
        assertEquals(0, new BigDecimal("2.00").compareTo(itemExtra.getUnitPriceSnapshot()));
        assertEquals(extra, itemExtra.getExtra());
    }
}
