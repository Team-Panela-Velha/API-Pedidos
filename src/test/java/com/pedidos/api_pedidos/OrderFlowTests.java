package com.pedidos.api_pedidos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import com.pedidos.api_pedidos.exception.ConflictException;

import com.pedidos.api_pedidos.domain.entity.*;
import com.pedidos.api_pedidos.dto.order.CreateOrderRequest;
import com.pedidos.api_pedidos.dto.order_item.OrderItemRequest;
import com.pedidos.api_pedidos.repository.*;
import com.pedidos.api_pedidos.service.*;

/**
 * Testes de unidade do fluxo de pedido e comanda.
 *
 * <p>Classes testadas: {@link OrderService} (marcar entregue, criar pedido) e {@link TabService}
 * (fechar comanda, recalcular total).
 *
 * <p>Regras de negócio cobertas:
 * <ul>
 *   <li>RN01: taxa de serviço de 5% somada ao subtotal (inclusive adicionais cobrados por unidade);</li>
 *   <li>RN05: comanda passa de ABERTA para FECHADA;</li>
 *   <li>RN06: comanda com pedido não entregue não pode ser fechada.</li>
 * </ul>
 * Também cobre validações de pedido fora da lista RN01–RN06: produto indisponível, entrega idempotente
 * e reenvio com o mesmo clientRequestId.
 *
 * <p>Legenda dos dublês de teste usados nos comentários:
 * <ul>
 *   <li>MOCK = objeto falso do Mockito que substitui uma dependência (repositório/serviço) para isolar
 *       a classe testada, sem banco;</li>
 *   <li>STUB = resposta pré-programada de um mock (when(...).thenReturn(...));</li>
 *   <li>DRIVER = o próprio método de teste, que chama a unidade testada e verifica o resultado.</li>
 * </ul>
 */
class OrderFlowTests {
    @Test
    void markingDeliveredIsIdempotentAndUsesServerTimestamp() {
        // MOCK: repositórios de pedido, comanda e item substituem o banco para isolar o OrderService
        OrderRepository orders = mock(OrderRepository.class);
        TabRepository tabs = mock(TabRepository.class);
        OrderItemRepository items = mock(OrderItemRepository.class);
        // DADOS DE TESTE: comanda 1 da mesa A1 com o pedido 2 (entidades reais, não são mocks)
        TabEntity tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        tab.setId(1L);
        OrderEntity order = new OrderEntity(tab);
        order.setId(2L);
        // STUB: o pedido 2 e a comanda 1 existem; o save devolve o próprio pedido; o pedido não tem itens
        when(orders.findByIdForUpdate(2L)).thenReturn(Optional.of(order));
        when(orders.save(order)).thenReturn(order);
        when(tabs.findByIdForUpdate(1L)).thenReturn(Optional.of(tab));
        when(items.findByOrderId(2L)).thenReturn(List.of());
        // MOCK: demais dependências (extras, produtos, FCM, TabService) não são usadas neste cenário
        OrderService service = new OrderService(orders, tabs, items, mock(ItemExtraRepository.class),
                mock(ProductRepository.class), mock(ExtraRepository.class), mock(ProductExtraRepository.class),
                mock(FcmService.class), mock(TabService.class));

        // DRIVER: marca o pedido 2 como entregue duas vezes seguidas
        service.markDelivered(2L);
        Instant firstTimestamp = order.getDeliveredAt();
        service.markDelivered(2L);

        // VERIFICAÇÃO: entregue, horário do servidor mantido na 2ª chamada e save executado uma única vez
        assertEquals(Boolean.TRUE, order.getDelivered());
        assertNotNull(firstTimestamp);
        assertEquals(firstTimestamp, order.getDeliveredAt());
        verify(orders, times(1)).save(order);
        verify(orders, times(2)).findByIdForUpdate(2L);
        verify(tabs, times(2)).findByIdForUpdate(1L);
    }

    @Test
    void closingTabWithPendingOrdersIsRejectedAndUsesTabLock() {
        // MOCK: repositórios de comanda e pedido substituem o banco para isolar o TabService
        TabRepository tabs = mock(TabRepository.class);
        OrderRepository orders = mock(OrderRepository.class);
        // DADOS DE TESTE: comanda 1 aberta da mesa A1
        TabEntity tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        tab.setId(1L);
        // STUB: a comanda 1 existe e possui 2 pedidos não entregues (RN06)
        when(tabs.findByIdForUpdate(1L)).thenReturn(Optional.of(tab));
        when(orders.countByTabIdAndDeliveredFalse(1L)).thenReturn(2L);
        // MOCK: mesas, itens, extras e usuários não participam; a lambda é um stub de "sem usuário logado"
        TabService service = new TabService(tabs, mock(TableRepository.class), orders,
                mock(OrderItemRepository.class), mock(ItemExtraRepository.class), mock(UserRepository.class),
                () -> Optional.empty());

        // DRIVER: tenta fechar a comanda 1 e captura a exceção esperada
        ConflictException error = assertThrows(ConflictException.class, () -> service.closeTab(1L));

        // VERIFICAÇÃO: mensagem de conflito, comanda lida com lock e nunca salva
        assertEquals("A comanda possui 2 pedido(s) não entregue(s)", error.getMessage());
        verify(tabs).findByIdForUpdate(1L);
        verify(tabs, never()).save(any());
    }

    @Test
    void closingTabWithoutOrdersIsAllowed() {
        // MOCK: repositórios de comanda e pedido substituem o banco para isolar o TabService
        TabRepository tabs = mock(TabRepository.class);
        OrderRepository orders = mock(OrderRepository.class);
        // DADOS DE TESTE: comanda 1 aberta da mesa A1
        TabEntity tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        tab.setId(1L);
        // STUB: a comanda 1 existe, não tem pedido pendente e o save devolve a própria comanda
        when(tabs.findByIdForUpdate(1L)).thenReturn(Optional.of(tab));
        when(orders.countByTabIdAndDeliveredFalse(1L)).thenReturn(0L);
        when(tabs.save(tab)).thenReturn(tab);
        // MOCK: mesas, itens, extras e usuários não participam; a lambda é um stub de "sem usuário logado"
        TabService service = new TabService(tabs, mock(TableRepository.class), orders,
                mock(OrderItemRepository.class), mock(ItemExtraRepository.class), mock(UserRepository.class),
                () -> Optional.empty());

        // DRIVER: fecha a comanda 1
        service.closeTab(1L);

        // VERIFICAÇÃO: a comanda passou de ABERTA para FECHADA (RN05) e foi salva
        assertEquals(Boolean.TRUE, tab.getClosed());
        verify(tabs).save(tab);
    }

    @Test
    void extrasAreChargedForEveryUnit() {
        // MOCK: repositórios de comanda, pedido, item, adicional e mesa substituem o banco
        TabRepository tabs = mock(TabRepository.class);
        OrderRepository orders = mock(OrderRepository.class);
        OrderItemRepository items = mock(OrderItemRepository.class);
        ItemExtraRepository itemExtras = mock(ItemExtraRepository.class);
        TableRepository tables = mock(TableRepository.class);
        // DADOS DE TESTE: 2 unidades a R$ 10,00 com adicional cujo preço salvo é R$ 3,00 (depois muda para 9)
        TabEntity tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        tab.setId(1L);
        OrderEntity order = new OrderEntity(tab);
        order.setId(2L);
        OrderItemEntity item = new OrderItemEntity(null, order, (short) 2, null, new BigDecimal("10.00"));
        item.setId(3L);
        ExtraEntity extra = new ExtraEntity("Abacate", new BigDecimal("3.00"));
        ItemExtraEntity selectedExtra = new ItemExtraEntity(item, extra);
        extra.setPrice(new BigDecimal("9.00"));
        // STUB: a comanda 1 tem o pedido 2, com o item 3 e um adicional selecionado
        when(tabs.findById(1L)).thenReturn(Optional.of(tab));
        when(orders.findByTabId(1L)).thenReturn(List.of(order));
        when(items.findByOrderId(2L)).thenReturn(List.of(item));
        when(itemExtras.findByOrderItemId(3L)).thenReturn(List.of(selectedExtra));

        // DRIVER: recalcula o total da comanda 1 (UserRepository é mock e a lambda é stub de "sem usuário")
        new TabService(tabs, tables, orders, items, itemExtras,
                mock(UserRepository.class), () -> Optional.empty())
                .recalculateTotalValue(1L);

        // VERIFICAÇÃO: (2 x 10 + 2 x 3) + taxa de 5% (RN01) = 27,30 e a comanda foi salva
        assertEquals(new BigDecimal("27.30"), tab.getTotalValue());
        verify(tabs).save(tab);
    }

    @Test
    void unavailableProductIsRejectedBeforeOrderIsSaved() {
        // MOCK: todas as dependências do OrderService (repositórios, FCM e TabService), sem banco
        OrderRepository orders = mock(OrderRepository.class);
        TabRepository tabs = mock(TabRepository.class);
        OrderItemRepository items = mock(OrderItemRepository.class);
        ItemExtraRepository itemExtras = mock(ItemExtraRepository.class);
        ProductRepository products = mock(ProductRepository.class);
        ExtraRepository extras = mock(ExtraRepository.class);
        ProductExtraRepository productExtras = mock(ProductExtraRepository.class);
        FcmService fcm = mock(FcmService.class);
        TabService tabService = mock(TabService.class);
        // STUB: a comanda 1 existe e o produto 2 existe, mas está marcado como indisponível
        TabEntity tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        when(tabs.findByIdForUpdate(1L)).thenReturn(Optional.of(tab));
        ProductEntity product = new ProductEntity("Poke", BigDecimal.TEN, null, null, null);
        product.setAvailable(false);
        when(products.findByIdAndDeletedAtIsNull(2L)).thenReturn(Optional.of(product));
        // DADOS DE TESTE: requisição com 1 unidade do produto 2 para a comanda 1
        OrderItemRequest item = new OrderItemRequest();
        item.setProductId(2L);
        item.setQuantity((short) 1);
        CreateOrderRequest request = new CreateOrderRequest();
        request.setTabId(1L);
        request.setItems(List.of(item));

        // DRIVER: cria o OrderService com os mocks e tenta criar o pedido, esperando exceção
        OrderService service = new OrderService(orders, tabs, items, itemExtras, products, extras, productExtras, fcm, tabService);
        assertThrows(ResponseStatusException.class, () -> service.create(request));
        // VERIFICAÇÃO: o pedido nunca chegou a ser salvo
        verify(orders, never()).save(any());
    }

    @Test
    void retryWithSameRequestIdReturnsExistingOrder() {
        // MOCK: repositórios de pedido, comanda e item substituem o banco para isolar o OrderService
        OrderRepository orders = mock(OrderRepository.class);
        TabRepository tabs = mock(TabRepository.class);
        OrderItemRepository items = mock(OrderItemRepository.class);
        // DADOS DE TESTE: pedido 9 já gravado com clientRequestId "request-1"
        TabEntity tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        tab.setId(1L);
        OrderEntity existing = new OrderEntity(tab);
        existing.setId(9L);
        existing.setClientRequestId("request-1");
        // STUB: simula reenvio do app: já existe um pedido com o mesmo clientRequestId
        when(orders.findByClientRequestId("request-1")).thenReturn(Optional.of(existing));
        // DADOS DE TESTE: mesma requisição reenviada com "request-1"
        OrderItemRequest item = new OrderItemRequest();
        item.setProductId(2L);
        item.setQuantity((short) 1);
        CreateOrderRequest request = new CreateOrderRequest();
        request.setTabId(1L);
        request.setClientRequestId("request-1");
        request.setItems(List.of(item));
        // MOCK: demais dependências (extras, produtos, FCM, TabService) não são usadas neste cenário
        OrderService service = new OrderService(orders, tabs, items, mock(ItemExtraRepository.class),
                mock(ProductRepository.class), mock(ExtraRepository.class), mock(ProductExtraRepository.class),
                mock(FcmService.class), mock(TabService.class));

        // DRIVER + VERIFICAÇÃO: create devolve o pedido 9 existente e nada novo é salvo
        assertEquals(9L, service.create(request).getId());
        verify(orders, never()).save(any());
    }
}
