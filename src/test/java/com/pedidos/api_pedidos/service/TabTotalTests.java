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

/*
 * Testes de unidade do cálculo do total da comanda.
 *
 * Classe testada: TabService (método recalculateTotalValue), com o TabFinancialCalculator real.
 *
 * Regras de negócio cobertas:
 *  - RN01: taxa de serviço de 5% sobre o subtotal (ex.: 10,00 -> 10,50; 100,00 -> 105,00);
 *  - RN02: desconto de 10% sobre subtotal + taxa (200,00 + 10,00 = 210,00 -> 189,00).
 *    A faixa de 15% não é exercitada neste arquivo.
 *
 * Legenda dos dublês de teste usados nos comentários:
 *  - MOCK = objeto falso do Mockito que substitui uma dependência (repositório/serviço) para isolar
 *    a classe testada, sem banco;
 *  - STUB = resposta pré-programada de um mock (when(...).thenReturn(...));
 *  - DRIVER = o próprio método de teste, que chama a unidade testada e verifica o resultado.
 */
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
        // MOCK: repositórios de comanda, pedido, item e adicional substituem o banco em todos os testes
        tabs = mock(TabRepository.class);
        orders = mock(OrderRepository.class);
        items = mock(OrderItemRepository.class);
        itemExtras = mock(ItemExtraRepository.class);
        // DADOS DE TESTE: comanda 1 da mesa A1 com total inicial zero
        tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        tab.setId(1L);
        // MOCK: mesas e usuários não participam do cálculo; a lambda é um stub de "sem usuário logado"
        service = new TabService(tabs, mock(TableRepository.class), orders, items, itemExtras,
                mock(UserRepository.class), () -> Optional.empty());
        // STUB: a comanda 1 existe no "banco"
        when(tabs.findById(1L)).thenReturn(Optional.of(tab));
    }

    @ParameterizedTest(name = "TU17 subtotal {0} × quantidade {1} = {2}")
    @MethodSource("productTotals")
    @DisplayName("TU17: subtotal usa o preço unitário salvo no item")
    void calculatesProductTotals(String unitPrice, short quantity, String expected) {
        // DADOS DE TESTE: pedido 2 com um item de preço unitário e quantidade vindos do @MethodSource
        OrderEntity order = new OrderEntity(tab);
        order.setId(2L);
        OrderItemEntity item = new OrderItemEntity(null, order, quantity, null, new BigDecimal(unitPrice));
        item.setId(3L);
        // STUB: a comanda 1 tem só o pedido 2, com o item 3 e sem adicionais
        when(orders.findByTabId(1L)).thenReturn(List.of(order));
        when(items.findByOrderId(2L)).thenReturn(List.of(item));
        when(itemExtras.findByOrderItemId(3L)).thenReturn(List.of());

        // DRIVER: recalcula o total da comanda 1
        service.recalculateTotalValue(1L);

        // VERIFICAÇÃO: total = preço x quantidade + taxa de 5% (RN01) e a comanda foi salva
        assertEquals(0, new BigDecimal(expected).compareTo(tab.getTotalValue()));
        verify(tabs).save(tab);
    }

    static Stream<Arguments> productTotals() {
        return Stream.of(Arguments.of("10.00", (short) 1, "10.50"),
                Arguments.of("10.00", (short) 10, "105.00"),
                Arguments.of("0.99", (short) 3, "3.12"));
    }

    @Test
    @DisplayName("TU17: extras usam o preço salvo no momento da seleção")
    void usesExtraPriceSnapshot() {
        // DADOS DE TESTE: 2 unidades a R$ 10,00 com um adicional salvo a R$ 2,00
        OrderEntity order = new OrderEntity(tab);
        order.setId(2L);
        OrderItemEntity item = new OrderItemEntity(null, order, (short) 2, null, new BigDecimal("10.00"));
        item.setId(3L);
        com.pedidos.api_pedidos.domain.entity.ExtraEntity snapExtra =
                new com.pedidos.api_pedidos.domain.entity.ExtraEntity("Snapshot", new BigDecimal("2.00"));
        ItemExtraEntity snapshot = new ItemExtraEntity(item, snapExtra);
        // STUB: a comanda 1 tem o pedido 2, com o item 3 e o adicional selecionado
        when(orders.findByTabId(1L)).thenReturn(List.of(order));
        when(items.findByOrderId(2L)).thenReturn(List.of(item));
        when(itemExtras.findByOrderItemId(3L)).thenReturn(List.of(snapshot));

        // DRIVER: recalcula o total da comanda 1
        service.recalculateTotalValue(1L);

        // VERIFICAÇÃO: (2 x 10 + 2 x 2) + taxa de 5% (RN01) = 25,20
        assertEquals(0, new BigDecimal("25.20").compareTo(tab.getTotalValue()));
    }

    @Test
    @DisplayName("TU05: pedidos anteriores são somados uma única vez sem reaplicar taxa")
    void sumsAllOrdersFromItemSnapshots() {
        // DADOS DE TESTE: dois pedidos (2 e 3), cada um com 1 item de R$ 100,00
        OrderEntity first = new OrderEntity(tab);
        first.setId(2L);
        OrderEntity second = new OrderEntity(tab);
        second.setId(3L);
        OrderItemEntity firstItem = new OrderItemEntity(null, first, (short) 1, null, new BigDecimal("100.00"));
        firstItem.setId(4L);
        OrderItemEntity secondItem = new OrderItemEntity(null, second, (short) 1, null, new BigDecimal("100.00"));
        secondItem.setId(5L);
        // STUB: a comanda 1 tem os pedidos 2 e 3, cada um com seu item e sem adicionais
        when(orders.findByTabId(1L)).thenReturn(List.of(first, second));
        when(items.findByOrderId(2L)).thenReturn(List.of(firstItem));
        when(items.findByOrderId(3L)).thenReturn(List.of(secondItem));
        when(itemExtras.findByOrderItemId(4L)).thenReturn(List.of());
        when(itemExtras.findByOrderItemId(5L)).thenReturn(List.of());

        // DRIVER: recalcula o total da comanda 1
        service.recalculateTotalValue(1L);

        // VERIFICAÇÃO: 200 + 5% (RN01) = 210; menos 10% de desconto sobre subtotal + taxa (RN02) = 189
        assertEquals(0, new BigDecimal("189.00").compareTo(tab.getTotalValue()));
    }

    @Test
    @DisplayName("TU09: comanda inexistente não é salva")
    void rejectsMissingTab() {
        // STUB: a comanda 9 não existe no "banco"
        when(tabs.findById(9L)).thenReturn(Optional.empty());
        // DRIVER + VERIFICAÇÃO: recalcular a comanda 9 deve lançar exceção
        assertThrows(RuntimeException.class, () -> service.recalculateTotalValue(9L));
    }
}
