package com.pedidos.api_pedidos.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.pedidos.api_pedidos.domain.entity.ItemExtraEntity;
import com.pedidos.api_pedidos.domain.entity.OrderEntity;
import com.pedidos.api_pedidos.domain.entity.OrderItemEntity;
import com.pedidos.api_pedidos.domain.entity.TabEntity;
import com.pedidos.api_pedidos.domain.entity.TableEntity;
import com.pedidos.api_pedidos.repository.ItemExtraRepository;
import com.pedidos.api_pedidos.repository.OrderItemRepository;
import com.pedidos.api_pedidos.repository.OrderRepository;
import com.pedidos.api_pedidos.repository.TabRepository;
import com.pedidos.api_pedidos.repository.TableRepository;
import com.pedidos.api_pedidos.repository.UserRepository;

/** Mockito repositories isolate the real TabService aggregation and snapshot rules. */
class TabTotalTests {
    private TabRepository tabs;
    private OrderRepository orders;
    private OrderItemRepository items;
    private ItemExtraRepository itemExtras;
    private TabEntity tab;
    private TabService service;

    @BeforeEach
    void setUp() {
        tabs = mock(TabRepository.class);
        orders = mock(OrderRepository.class);
        items = mock(OrderItemRepository.class);
        itemExtras = mock(ItemExtraRepository.class);
        tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        tab.setId(1L);
        service = new TabService(tabs, mock(TableRepository.class), orders, items, itemExtras,
                mock(UserRepository.class), mock(org.springframework.data.domain.AuditorAware.class));
        when(tabs.findById(1L)).thenReturn(Optional.of(tab));
    }

    @ParameterizedTest(name = "TU17 subtotal {0} × quantidade {1} = {2}")
    @MethodSource("productTotals")
    @DisplayName("TU17: subtotal usa o preço unitário salvo no item")
    void calculatesProductTotals(String unitPrice, short quantity, String expected) {
        OrderEntity order = new OrderEntity(tab);
        order.setId(2L);
        OrderItemEntity item = new OrderItemEntity(null, order, quantity, null, new BigDecimal(unitPrice));
        item.setId(3L);
        when(orders.findByTabId(1L)).thenReturn(List.of(order));
        when(items.findByOrderId(2L)).thenReturn(List.of(item));
        when(itemExtras.findByOrderItemId(3L)).thenReturn(List.of());

        service.recalculateTotalValue(1L);

        assertEquals(0, new BigDecimal(expected).compareTo(tab.getTotalValue()));
        verify(tabs).save(tab);
    }

    static Stream<Arguments> productTotals() {
        return Stream.of(Arguments.of("10.00", (short) 1, "10.00"),
                Arguments.of("10.00", (short) 10, "100.00"),
                Arguments.of("0.99", (short) 3, "2.97"));
    }

    @Test
    @DisplayName("TU17: extras usam o preço salvo no momento da seleção")
    void usesExtraPriceSnapshot() {
        OrderEntity order = new OrderEntity(tab);
        order.setId(2L);
        OrderItemEntity item = new OrderItemEntity(null, order, (short) 2, null, new BigDecimal("10.00"));
        item.setId(3L);
        com.pedidos.api_pedidos.domain.entity.ExtraEntity snapExtra =
                new com.pedidos.api_pedidos.domain.entity.ExtraEntity("Snapshot", new BigDecimal("2.00"));
        ItemExtraEntity snapshot = new ItemExtraEntity(item, snapExtra);
        when(orders.findByTabId(1L)).thenReturn(List.of(order));
        when(items.findByOrderId(2L)).thenReturn(List.of(item));
        when(itemExtras.findByOrderItemId(3L)).thenReturn(List.of(snapshot));

        service.recalculateTotalValue(1L);

        assertEquals(0, new BigDecimal("24.00").compareTo(tab.getTotalValue()));
    }

    @Test
    @DisplayName("TU05: pedidos anteriores são somados uma única vez sem reaplicar taxa")
    void sumsAllOrdersFromItemSnapshots() {
        OrderEntity first = new OrderEntity(tab);
        first.setId(2L);
        OrderEntity second = new OrderEntity(tab);
        second.setId(3L);
        OrderItemEntity firstItem = new OrderItemEntity(null, first, (short) 1, null, new BigDecimal("100.00"));
        firstItem.setId(4L);
        OrderItemEntity secondItem = new OrderItemEntity(null, second, (short) 1, null, new BigDecimal("100.00"));
        secondItem.setId(5L);
        when(orders.findByTabId(1L)).thenReturn(List.of(first, second));
        when(items.findByOrderId(2L)).thenReturn(List.of(firstItem));
        when(items.findByOrderId(3L)).thenReturn(List.of(secondItem));
        when(itemExtras.findByOrderItemId(4L)).thenReturn(List.of());
        when(itemExtras.findByOrderItemId(5L)).thenReturn(List.of());

        service.recalculateTotalValue(1L);

        assertEquals(0, new BigDecimal("200.00").compareTo(tab.getTotalValue()));
    }

    @Test
    @DisplayName("TU09: comanda inexistente não é salva")
    void rejectsMissingTab() {
        when(tabs.findById(9L)).thenReturn(Optional.empty());
        assertThrows(RuntimeException.class, () -> service.recalculateTotalValue(9L));
    }
}
