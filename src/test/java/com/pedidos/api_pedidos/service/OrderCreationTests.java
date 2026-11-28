package com.pedidos.api_pedidos.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.inOrder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import com.pedidos.api_pedidos.domain.entity.OrderEntity;
import com.pedidos.api_pedidos.domain.entity.ProductEntity;
import com.pedidos.api_pedidos.domain.entity.TabEntity;
import com.pedidos.api_pedidos.domain.entity.TableEntity;
import com.pedidos.api_pedidos.dto.order.CreateOrderRequest;
import com.pedidos.api_pedidos.dto.order_item.OrderItemRequest;
import com.pedidos.api_pedidos.repository.ExtraRepository;
import com.pedidos.api_pedidos.repository.ItemExtraRepository;
import com.pedidos.api_pedidos.repository.OrderItemRepository;
import com.pedidos.api_pedidos.repository.OrderRepository;
import com.pedidos.api_pedidos.repository.ProductExtraRepository;
import com.pedidos.api_pedidos.repository.ProductRepository;
import com.pedidos.api_pedidos.repository.TabRepository;

/** Unit tests isolate OrderService with Mockito repository and notification doubles. */
class OrderCreationTests {
    private OrderRepository orders;
    private TabRepository tabs;
    private OrderItemRepository items;
    private ProductRepository products;
    private FcmService notifications;
    private TabService tabService;
    private OrderService service;
    private TabEntity tab;

    @BeforeEach
    void setUp() {
        orders = mock(OrderRepository.class);
        tabs = mock(TabRepository.class);
        items = mock(OrderItemRepository.class);
        products = mock(ProductRepository.class);
        notifications = mock(FcmService.class);
        tabService = mock(TabService.class);
        tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        tab.setId(10L);
        service = new OrderService(orders, tabs, items, mock(ItemExtraRepository.class), products,
                mock(ExtraRepository.class), mock(ProductExtraRepository.class), notifications, tabService);
    }

    @Test
    @DisplayName("TU08: carrinho vazio é rejeitado antes de consultar ou gravar dados")
    void rejectsNullAndEmptyRequests() {
        assertThrows(ResponseStatusException.class, () -> service.create((CreateOrderRequest) null));
        CreateOrderRequest empty = new CreateOrderRequest();
        empty.setTabId(10L);
        empty.setItems(List.of());
        assertThrows(ResponseStatusException.class, () -> service.create(empty));
        verify(orders, never()).save(any());
        verify(tabs, never()).findByIdForUpdate(any());
    }

    @Test
    @DisplayName("TU06: quantidade zero ou negativa é rejeitada sem persistência")
    void rejectsNonPositiveQuantities() {
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        for (short quantity : new short[]{0, -1}) {
            OrderItemRequest item = item((short) quantity);
            assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,
                    assertThrows(ResponseStatusException.class, () -> service.create(request(item))).getStatusCode());
        }
        verify(orders, never()).save(any());
    }

    @Test
    @DisplayName("TU09: item inexistente e produto indisponível são rejeitados")
    void rejectsMissingAndUnavailableProducts() {
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        OrderItemRequest item = item((short) 1);
        when(products.findByIdAndDeletedAtIsNull(7L)).thenReturn(Optional.empty());
        assertThrows(ResponseStatusException.class, () -> service.create(request(item)));
        ProductEntity unavailable = new ProductEntity("Poke", BigDecimal.TEN, null, null, null);
        unavailable.setId(7L);
        unavailable.setAvailable(false);
        when(products.findByIdAndDeletedAtIsNull(7L)).thenReturn(Optional.of(unavailable));
        assertEquals(HttpStatus.CONFLICT,
                assertThrows(ResponseStatusException.class, () -> service.create(request(item))).getStatusCode());
        verify(orders, never()).save(any());
    }

    @Test
    @DisplayName("TU09: comanda inexistente ou fechada não recebe pedido")
    void rejectsMissingOrClosedTab() {
        OrderItemRequest item = item((short) 1);
        assertThrows(RuntimeException.class, () -> service.create(request(item)));
        tab.setClosed(true);
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        assertThrows(RuntimeException.class, () -> service.create(request(item)));
        verify(orders, never()).save(any());
    }

    @Test
    @DisplayName("TU06: limite de 30 unidades é aceito pelo contrato atual da API")
    void acceptsQuantityThirty() {
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        ProductEntity product = new ProductEntity("Poke", new BigDecimal("12.50"), null, null, null);
        product.setId(7L);
        when(products.findByIdAndDeletedAtIsNull(7L)).thenReturn(Optional.of(product));
        OrderEntity saved = new OrderEntity(tab);
        saved.setId(20L);
        when(orders.save(any(OrderEntity.class))).thenReturn(saved);
        when(items.save(any())).thenAnswer(call -> call.getArgument(0));
        when(items.findByOrderId(20L)).thenReturn(List.of());

        service.create(request(item((short) 30)));

        verify(orders).save(any(OrderEntity.class));
        verify(items).save(any());
    }

    @Test
    @DisplayName("TU01/TU10/TU16: pedido válido persiste itens e notifica após recalcular a comanda")
    void createsOrderWithItemsSnapshotsAndNotifications() {
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        ProductEntity product = new ProductEntity("Poke", new BigDecimal("12.50"), null, null, null);
        product.setId(7L);
        when(products.findByIdAndDeletedAtIsNull(7L)).thenReturn(Optional.of(product));
        OrderEntity saved = new OrderEntity(tab);
        saved.setId(20L);
        when(orders.save(any(OrderEntity.class))).thenReturn(saved);
        when(items.save(any())).thenAnswer(call -> call.getArgument(0));
        when(items.findByOrderId(20L)).thenReturn(List.of());
        CreateOrderRequest request = request(item((short) 2));
        request.getItems().getFirst().setObservation("Sem cebola");

        var response = service.create(request);

        ArgumentCaptor<com.pedidos.api_pedidos.domain.entity.OrderItemEntity> itemCaptor =
                ArgumentCaptor.forClass(com.pedidos.api_pedidos.domain.entity.OrderItemEntity.class);
        verify(items).save(itemCaptor.capture());
        assertEquals(new BigDecimal("12.50"), itemCaptor.getValue().getUnitPriceSnapshot());
        assertEquals("Sem cebola", itemCaptor.getValue().getObservation());
        assertEquals((short) 2, itemCaptor.getValue().getQuantity());
        assertEquals(com.pedidos.api_pedidos.domain.enums.OrderStatus.RECEIVED, response.getStatus());
        assertEquals(20L, response.getId());
        InOrder sideEffects = inOrder(tabService, notifications);
        sideEffects.verify(tabService).recalculateTotalValue(10L);
        sideEffects.verify(notifications).notifyKitchen(20L);
        sideEffects.verify(notifications).notifyWaiter(10L);
    }

    @Test
    @DisplayName("TU06/VL07: soma de linhas repetidas acima de 30 é rejeitada antes de gravar")
    void rejectsRepeatedProductQuantityOverThirty() {
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        CreateOrderRequest request = request(item((short) 15), item((short) 16));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,
                assertThrows(ResponseStatusException.class, () -> service.create(request)).getStatusCode());

        verify(products, times(1)).findByIdAndDeletedAtIsNull(7L);
        verify(orders, never()).save(any());
        verify(notifications, never()).notifyKitchen(any());
    }

    private static CreateOrderRequest request(OrderItemRequest... items) {
        CreateOrderRequest request = new CreateOrderRequest();
        request.setTabId(10L);
        request.setItems(List.of(items));
        return request;
    }

    private static OrderItemRequest item(short quantity) {
        OrderItemRequest item = new OrderItemRequest();
        item.setProductId(7L);
        item.setQuantity(quantity);
        return item;
    }
}
