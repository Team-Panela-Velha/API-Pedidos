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

/*
 * Testes de unidade da criação de pedidos.
 *
 * Classe testada: OrderService (método create).
 *
 * Regras de negócio cobertas:
 *  - RN03: máximo de 30 unidades do mesmo produto por pedido (30 aceito; 15 + 16 em linhas repetidas
 *    rejeitado).
 * Também cobre validações de entrada fora da lista RN01–RN06: carrinho vazio, quantidade zero/negativa,
 * produto inexistente/indisponível, comanda inexistente ou já FECHADA, snapshot do preço unitário e
 * ordem das notificações (recalcular comanda -> cozinha -> garçom).
 *
 * Legenda dos dublês de teste usados nos comentários:
 *  - MOCK = objeto falso do Mockito que substitui uma dependência (repositório/serviço) para isolar
 *    a classe testada, sem banco;
 *  - STUB = resposta pré-programada de um mock (when(...).thenReturn(...));
 *  - DRIVER = o próprio método de teste, que chama a unidade testada e verifica o resultado.
 */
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
        // MOCK: repositórios, FcmService (push) e TabService substituem banco e notificações reais
        orders = mock(OrderRepository.class);
        tabs = mock(TabRepository.class);
        items = mock(OrderItemRepository.class);
        products = mock(ProductRepository.class);
        notifications = mock(FcmService.class);
        tabService = mock(TabService.class);
        // DADOS DE TESTE: comanda 10 aberta da mesa A1
        tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        tab.setId(10L);
        // MOCK: repositórios de adicionais também são mocks; o OrderService é a única classe real
        service = new OrderService(orders, tabs, items, mock(ItemExtraRepository.class), products,
                mock(ExtraRepository.class), mock(ProductExtraRepository.class), notifications, tabService);
    }

    @Test
    @DisplayName("TU08: carrinho vazio é rejeitado antes de consultar ou gravar dados")
    void rejectsNullAndEmptyRequests() {
        // DRIVER: cria pedido com requisição nula e depois com lista de itens vazia; ambos devem falhar
        assertThrows(ResponseStatusException.class, () -> service.create((CreateOrderRequest) null));
        CreateOrderRequest empty = new CreateOrderRequest();
        empty.setTabId(10L);
        empty.setItems(List.of());
        assertThrows(ResponseStatusException.class, () -> service.create(empty));
        // VERIFICAÇÃO: nenhum mock foi chamado: nada salvo e a comanda nem foi consultada
        verify(orders, never()).save(any());
        verify(tabs, never()).findByIdForUpdate(any());
    }

    @Test
    @DisplayName("TU06: quantidade zero ou negativa é rejeitada sem persistência")
    void rejectsNonPositiveQuantities() {
        // STUB: a comanda 10 existe e está aberta
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        // DRIVER: tenta criar pedido com quantidade 0 e -1, esperando HTTP 422 em cada uma
        for (short quantity : new short[]{0, -1}) {
            OrderItemRequest item = item((short) quantity);
            assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,
                    assertThrows(ResponseStatusException.class, () -> service.create(request(item))).getStatusCode());
        }
        // VERIFICAÇÃO: nenhum pedido foi salvo
        verify(orders, never()).save(any());
    }

    @Test
    @DisplayName("TU09: item inexistente e produto indisponível são rejeitados")
    void rejectsMissingAndUnavailableProducts() {
        // STUB: a comanda 10 existe e o produto 7 não existe (ou foi excluído)
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        OrderItemRequest item = item((short) 1);
        when(products.findByIdAndDeletedAtIsNull(7L)).thenReturn(Optional.empty());
        // DRIVER: o pedido com produto inexistente deve falhar
        assertThrows(ResponseStatusException.class, () -> service.create(request(item)));
        // STUB: agora o produto 7 existe, mas está indisponível
        ProductEntity unavailable = new ProductEntity("Poke", BigDecimal.TEN, null, null, null);
        unavailable.setId(7L);
        unavailable.setAvailable(false);
        when(products.findByIdAndDeletedAtIsNull(7L)).thenReturn(Optional.of(unavailable));
        // DRIVER + VERIFICAÇÃO: o pedido com produto indisponível falha com HTTP 409 e nada é salvo
        assertEquals(HttpStatus.CONFLICT,
                assertThrows(ResponseStatusException.class, () -> service.create(request(item))).getStatusCode());
        verify(orders, never()).save(any());
    }

    @Test
    @DisplayName("TU09: comanda inexistente ou fechada não recebe pedido")
    void rejectsMissingOrClosedTab() {
        // DRIVER: sem stub, o mock de comandas devolve Optional vazio (comanda inexistente) e create falha
        OrderItemRequest item = item((short) 1);
        assertThrows(RuntimeException.class, () -> service.create(request(item)));
        // STUB: agora a comanda 10 existe, mas já está FECHADA
        tab.setClosed(true);
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        // DRIVER + VERIFICAÇÃO: comanda fechada não recebe pedido e nada é salvo
        assertThrows(RuntimeException.class, () -> service.create(request(item)));
        verify(orders, never()).save(any());
    }

    @Test
    @DisplayName("TU06: limite de 30 unidades é aceito pelo contrato atual da API")
    void acceptsQuantityThirty() {
        // STUB: comanda 10 aberta e produto 7 disponível a R$ 12,50
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        ProductEntity product = new ProductEntity("Poke", new BigDecimal("12.50"), null, null, null);
        product.setId(7L);
        when(products.findByIdAndDeletedAtIsNull(7L)).thenReturn(Optional.of(product));
        // STUB: o save do pedido devolve o pedido 20 e o save do item devolve o próprio item recebido
        OrderEntity saved = new OrderEntity(tab);
        saved.setId(20L);
        when(orders.save(any(OrderEntity.class))).thenReturn(saved);
        when(items.save(any())).thenAnswer(call -> call.getArgument(0));
        when(items.findByOrderId(20L)).thenReturn(List.of());

        // DRIVER: cria pedido com exatamente 30 unidades (limite da RN03)
        service.create(request(item((short) 30)));

        // VERIFICAÇÃO: o pedido e o item foram gravados (30 está dentro do limite)
        verify(orders).save(any(OrderEntity.class));
        verify(items).save(any());
    }

    @Test
    @DisplayName("TU01/TU10/TU16: pedido válido persiste itens e notifica após recalcular a comanda")
    void createsOrderWithItemsSnapshotsAndNotifications() {
        // STUB: comanda 10 aberta e produto 7 disponível a R$ 12,50
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        ProductEntity product = new ProductEntity("Poke", new BigDecimal("12.50"), null, null, null);
        product.setId(7L);
        when(products.findByIdAndDeletedAtIsNull(7L)).thenReturn(Optional.of(product));
        // STUB: o save do pedido devolve o pedido 20 e o save do item devolve o próprio item recebido
        OrderEntity saved = new OrderEntity(tab);
        saved.setId(20L);
        when(orders.save(any(OrderEntity.class))).thenReturn(saved);
        when(items.save(any())).thenAnswer(call -> call.getArgument(0));
        when(items.findByOrderId(20L)).thenReturn(List.of());
        // DADOS DE TESTE: 2 unidades do produto 7 com a observação "Sem cebola"
        CreateOrderRequest request = request(item((short) 2));
        request.getItems().getFirst().setObservation("Sem cebola");

        // DRIVER: cria o pedido
        var response = service.create(request);

        // VERIFICAÇÃO: ArgumentCaptor captura o item enviado ao mock e confere preço salvo, observação e
        // quantidade; InOrder confere a ordem recalcular comanda -> notificar cozinha -> notificar garçom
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
        // STUB: a comanda 10 existe e está aberta
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        // DADOS DE TESTE: duas linhas do mesmo produto 7 (15 + 16 = 31 unidades, acima da RN03)
        CreateOrderRequest request = request(item((short) 15), item((short) 16));

        // DRIVER: tenta criar o pedido e espera HTTP 422
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY,
                assertThrows(ResponseStatusException.class, () -> service.create(request)).getStatusCode());

        // VERIFICAÇÃO: produto consultado uma vez, nada salvo e cozinha não notificada
        verify(products, times(1)).findByIdAndDeletedAtIsNull(7L);
        verify(orders, never()).save(any());
        verify(notifications, never()).notifyKitchen(any());
    }

    private static CreateOrderRequest request(OrderItemRequest... items) {
        // DADOS DE TESTE: helper que monta a requisição de pedido para a comanda 10 (DTO real, não é mock)
        CreateOrderRequest request = new CreateOrderRequest();
        request.setTabId(10L);
        request.setItems(List.of(items));
        return request;
    }

    private static OrderItemRequest item(short quantity) {
        // DADOS DE TESTE: helper que monta um item do produto 7 com a quantidade informada
        OrderItemRequest item = new OrderItemRequest();
        item.setProductId(7L);
        item.setQuantity(quantity);
        return item;
    }
}
