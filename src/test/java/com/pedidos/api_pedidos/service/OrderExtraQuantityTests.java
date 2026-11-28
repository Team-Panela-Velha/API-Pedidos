package com.pedidos.api_pedidos.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.web.server.ResponseStatusException;

import com.pedidos.api_pedidos.domain.entity.*;
import com.pedidos.api_pedidos.dto.order.CreateOrderRequest;
import com.pedidos.api_pedidos.dto.order_item.OrderItemRequest;
import com.pedidos.api_pedidos.dto.item_extra.ItemExtraRequest;
import com.pedidos.api_pedidos.repository.*;

/** Real OrderService plus Mockito persistence doubles exercise RN05 input validation. */
class OrderExtraQuantityTests {
    @ParameterizedTest(name = "RN05: adicional quantity={0} é aceito")
    @MethodSource("validQuantities")
    @DisplayName("RN05: aceita de uma a três unidades de um adicional permitido")
    void acceptsQuantitiesWithinLimit(short quantity) {
        Fixture f = new Fixture();
        f.configureValidPersistence();

        f.service.create(f.request(f.extra(quantity)));

        verify(f.itemExtras).save(any(ItemExtraEntity.class));
    }

    static Stream<Arguments> validQuantities() {
        return Stream.of(Arguments.of((short) 1), Arguments.of((short) 3));
    }

    @ParameterizedTest(name = "RN05: adicional quantity={0} é rejeitado")
    @MethodSource("invalidQuantities")
    @DisplayName("RN05: rejeita quantidades nulas, zero e acima de três antes de persistir")
    void rejectsInvalidQuantities(Short quantity) {
        Fixture f = new Fixture();
        ItemExtraRequest extra = f.extra(quantity);

        assertThrows(ResponseStatusException.class, () -> f.service.create(f.request(extra)));

        verify(f.orders, never()).save(any(OrderEntity.class));
        verify(f.itemExtras, never()).save(any(ItemExtraEntity.class));
    }

    static Stream<Arguments> invalidQuantities() {
        return Stream.of(Arguments.of(Short.valueOf((short) 0)),
                Arguments.of(Short.valueOf((short) 4)), Arguments.of((Short) null));
    }

    @org.junit.jupiter.api.Test
    @DisplayName("RN05/VL08: rejeita o mesmo adicional duplicado na lista de um item")
    void rejectsRepeatedExtraInSameItem() {
        Fixture f = new Fixture();
        ItemExtraRequest first = f.extra((short) 1);
        ItemExtraRequest second = f.extra((short) 2);

        assertThrows(ResponseStatusException.class, () -> f.service.create(f.request(first, second)));

        verify(f.orders, never()).save(any(OrderEntity.class));
    }

    @org.junit.jupiter.api.Test
    @DisplayName("RN05: rejeita adicional que não está associado ao produto")
    void rejectsExtraNotAllowedForProduct() {
        Fixture f = new Fixture();
        when(f.productExtras.findActiveByProductId(7L)).thenReturn(List.of());

        assertThrows(ResponseStatusException.class,
                () -> f.service.create(f.request(f.extra((short) 1))));

        verify(f.orders, never()).save(any(OrderEntity.class));
    }

    private static final class Fixture {
        final OrderRepository orders = mock(OrderRepository.class);
        final TabRepository tabs = mock(TabRepository.class);
        final OrderItemRepository items = mock(OrderItemRepository.class);
        final ItemExtraRepository itemExtras = mock(ItemExtraRepository.class);
        final ProductRepository products = mock(ProductRepository.class);
        final ExtraRepository extras = mock(ExtraRepository.class);
        final ProductExtraRepository productExtras = mock(ProductExtraRepository.class);
        final TabEntity tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        final ProductEntity product = new ProductEntity("Poke", BigDecimal.TEN, null, null, null);
        final ExtraEntity extra = new ExtraEntity("Abacate", new BigDecimal("2.50"));
        final OrderService service = new OrderService(orders, tabs, items, itemExtras, products,
                extras, productExtras, mock(FcmService.class), mock(TabService.class));

        Fixture() {
            tab.setId(10L);
            product.setId(7L);
            extra.setId(9L);
            when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
            when(products.findByIdAndDeletedAtIsNull(7L)).thenReturn(Optional.of(product));
            when(productExtras.findActiveByProductId(7L)).thenReturn(
                    List.of(new ProductExtraEntity(product, extra)));
        }

        void configureValidPersistence() {
            OrderEntity saved = new OrderEntity(tab);
            saved.setId(20L);
            when(orders.save(any(OrderEntity.class))).thenReturn(saved);
            when(items.save(any(OrderItemEntity.class))).thenAnswer(call -> call.getArgument(0));
            when(items.findByOrderId(20L)).thenReturn(List.of());
            when(extras.findByIdAndDeletedAtIsNull(9L)).thenReturn(Optional.of(extra));
        }

        ItemExtraRequest extra(Short quantity) {
            ItemExtraRequest request = new ItemExtraRequest();
            request.setExtraId(9L);
            request.setQuantity(quantity);
            return request;
        }

        CreateOrderRequest request(ItemExtraRequest... extraRequests) {
            OrderItemRequest item = new OrderItemRequest();
            item.setProductId(7L);
            item.setQuantity((short) 1);
            item.setExtras(List.of(extraRequests));
            CreateOrderRequest request = new CreateOrderRequest();
            request.setTabId(10L);
            request.setItems(List.of(item));
            return request;
        }
    }
}
