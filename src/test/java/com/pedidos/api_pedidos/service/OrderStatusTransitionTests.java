package com.pedidos.api_pedidos.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.pedidos.api_pedidos.domain.entity.OrderEntity;
import com.pedidos.api_pedidos.domain.entity.OrderItemEntity;
import com.pedidos.api_pedidos.domain.entity.TabEntity;
import com.pedidos.api_pedidos.domain.entity.TableEntity;
import com.pedidos.api_pedidos.domain.enums.OrderStatus;
import com.pedidos.api_pedidos.exception.ConflictException;
import com.pedidos.api_pedidos.repository.ItemExtraRepository;
import com.pedidos.api_pedidos.repository.OrderItemRepository;
import com.pedidos.api_pedidos.repository.OrderRepository;
import com.pedidos.api_pedidos.repository.ProductRepository;
import com.pedidos.api_pedidos.repository.TabRepository;

/** Mockito doubles isolate status persistence and side effects; the service and entities are real. */
class OrderStatusTransitionTests {
    @ParameterizedTest(name = "TU12-TU14: {0} → {1}")
    @MethodSource("validTransitions")
    @DisplayName("TU12-TU14: transições válidas atualizam pedido e itens")
    void validTransitionsUpdateOrderAndItems(OrderStatus from, OrderStatus to) {
        Fixture fixture = new Fixture(from, true);

        fixture.service.transitionStatus(2L, to);

        assertEquals(to, fixture.order.getStatus());
        assertEquals(to, fixture.item.getStatus());
        assertNotNull(fixture.order.getStatusUpdatedAt());
        verify(fixture.orders).save(fixture.order);
        verify(fixture.items).saveAll(List.of(fixture.item));
        if (to == OrderStatus.CANCELLED) {
            assertNotNull(fixture.order.getCancelledAt());
            verify(fixture.tabsTotal).recalculateTotalValue(1L);
        }
        if (to == OrderStatus.DELIVERED) {
            assertEquals(Boolean.TRUE, fixture.order.getDelivered());
            assertNotNull(fixture.order.getDeliveredAt());
        }
    }

    static Stream<Arguments> validTransitions() {
        return Stream.of(
                Arguments.of(OrderStatus.RECEIVED, OrderStatus.IN_PREPARATION),
                Arguments.of(OrderStatus.RECEIVED, OrderStatus.CANCELLED),
                Arguments.of(OrderStatus.IN_PREPARATION, OrderStatus.READY),
                Arguments.of(OrderStatus.IN_PREPARATION, OrderStatus.CANCELLED),
                Arguments.of(OrderStatus.READY, OrderStatus.DELIVERED));
    }

    @ParameterizedTest(name = "TU15: rejeita {0} → {1}")
    @MethodSource("invalidTransitions")
    @DisplayName("TU15: transições não permitidas preservam o status e não gravam")
    void invalidTransitionsKeepCurrentStatus(OrderStatus from, OrderStatus to) {
        Fixture fixture = new Fixture(from, true);

        assertThrows(ConflictException.class, () -> fixture.service.transitionStatus(2L, to));

        assertEquals(from, fixture.order.getStatus());
        verify(fixture.orders, never()).save(fixture.order);
        verify(fixture.items, never()).saveAll(org.mockito.ArgumentMatchers.anyList());
        verify(fixture.fcm, never()).notifyTable(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.any());
    }

    static Stream<Arguments> invalidTransitions() {
        return Stream.of(
                Arguments.of(OrderStatus.RECEIVED, OrderStatus.DELIVERED),
                Arguments.of(OrderStatus.READY, OrderStatus.RECEIVED),
                Arguments.of(OrderStatus.DELIVERED, OrderStatus.IN_PREPARATION),
                Arguments.of(OrderStatus.CANCELLED, OrderStatus.READY),
                Arguments.of(OrderStatus.READY, OrderStatus.CANCELLED));
    }

    @Test
    @DisplayName("TU09: transição falha se a comanda não existe")
    void missingTabDoesNotSaveOrder() {
        Fixture fixture = new Fixture(OrderStatus.RECEIVED, false);

        assertThrows(com.pedidos.api_pedidos.exception.ResourceNotFoundException.class,
                () -> fixture.service.transitionStatus(2L, OrderStatus.IN_PREPARATION));

        verify(fixture.orders, never()).save(fixture.order);
    }

    private static final class Fixture {
        final OrderRepository orders = mock(OrderRepository.class);
        final TabRepository tabs = mock(TabRepository.class);
        final OrderItemRepository items = mock(OrderItemRepository.class);
        final TabService tabsTotal = mock(TabService.class);
        final FcmService fcm = mock(FcmService.class);
        final TabEntity tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        final OrderEntity order;
        final OrderItemEntity item;
        final OrderService service;

        Fixture(OrderStatus status, boolean tabExists) {
            tab.setId(1L);
            tab.getTable().setId(5L);
            order = new OrderEntity(tab);
            order.setId(2L);
            order.setStatus(status);
            item = new OrderItemEntity(null, order, (short) 1, null, BigDecimal.ONE);
            item.setId(3L);
            when(orders.findByIdForUpdate(2L)).thenReturn(Optional.of(order));
            when(tabs.findByIdForUpdate(1L)).thenReturn(tabExists ? Optional.of(tab) : Optional.empty());
            when(orders.save(order)).thenReturn(order);
            when(items.findByOrderId(2L)).thenReturn(List.of(item));
            service = new OrderService(orders, tabs, items, mock(ItemExtraRepository.class),
                    mock(ProductRepository.class), mock(com.pedidos.api_pedidos.repository.ExtraRepository.class),
                    mock(com.pedidos.api_pedidos.repository.ProductExtraRepository.class), fcm, tabsTotal);
        }
    }
}
