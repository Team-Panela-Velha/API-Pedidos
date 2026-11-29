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

/*
 * Testes de unidade da validação de adicionais ao criar pedido.
 *
 * Classe testada: OrderService (método create).
 *
 * Regras de negócio cobertas:
 *  - RN04: máximo de 3 unidades do mesmo adicional por item (1 e 3 aceitos; 0, 4 e nulo rejeitados;
 *    o mesmo adicional repetido na lista de um item também é rejeitado).
 *    Obs.: os nomes/DisplayName dos testes usam o rótulo antigo "RN05" para esta mesma regra.
 * Também cobre a compatibilidade adicional x produto (adicional não associado ao produto é rejeitado),
 * que não está na lista RN01–RN06.
 *
 * Legenda dos dublês de teste usados nos comentários:
 *  - MOCK = objeto falso do Mockito que substitui uma dependência (repositório/serviço) para isolar
 *    a classe testada, sem banco;
 *  - STUB = resposta pré-programada de um mock (when(...).thenReturn(...));
 *  - DRIVER = o próprio método de teste, que chama a unidade testada e verifica o resultado.
 */
/** Real OrderService plus Mockito persistence doubles exercise RN05 input validation. */
class OrderExtraQuantityTests {
    @ParameterizedTest(name = "RN05: adicional quantity={0} é aceito")
    @MethodSource("validQuantities")
    @DisplayName("RN05: aceita de uma a três unidades de um adicional permitido")
    void acceptsQuantitiesWithinLimit(short quantity) {
        // MOCK + STUB: a Fixture cria os mocks e simula comanda, produto e adicional válidos e associados
        Fixture f = new Fixture();
        // STUB: os saves de pedido e item funcionam e o adicional 9 existe
        f.configureValidPersistence();

        // DRIVER: cria pedido com o adicional na quantidade vinda do @MethodSource (1 ou 3)
        f.service.create(f.request(f.extra(quantity)));

        // VERIFICAÇÃO: o adicional foi gravado no item
        verify(f.itemExtras).save(any(ItemExtraEntity.class));
    }

    static Stream<Arguments> validQuantities() {
        return Stream.of(Arguments.of((short) 1), Arguments.of((short) 3));
    }

    @ParameterizedTest(name = "RN05: adicional quantity={0} é rejeitado")
    @MethodSource("invalidQuantities")
    @DisplayName("RN05: rejeita quantidades nulas, zero e acima de três antes de persistir")
    void rejectsInvalidQuantities(Short quantity) {
        // MOCK + STUB: a Fixture cria os mocks e simula comanda, produto e adicional válidos e associados
        Fixture f = new Fixture();
        // DADOS DE TESTE: adicional com quantidade inválida vinda do @MethodSource (0, 4 ou nulo)
        ItemExtraRequest extra = f.extra(quantity);

        // DRIVER: tenta criar o pedido e espera exceção
        assertThrows(ResponseStatusException.class, () -> f.service.create(f.request(extra)));

        // VERIFICAÇÃO: nem o pedido nem o adicional foram gravados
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
        // MOCK + STUB: a Fixture cria os mocks e simula comanda, produto e adicional válidos e associados
        Fixture f = new Fixture();
        // DADOS DE TESTE: o mesmo adicional 9 duas vezes no item (1 + 2 = 3 unidades, mas duplicado)
        ItemExtraRequest first = f.extra((short) 1);
        ItemExtraRequest second = f.extra((short) 2);

        // DRIVER: tenta criar o pedido com o adicional duplicado e espera exceção
        assertThrows(ResponseStatusException.class, () -> f.service.create(f.request(first, second)));

        // VERIFICAÇÃO: o pedido não foi gravado
        verify(f.orders, never()).save(any(OrderEntity.class));
    }

    @org.junit.jupiter.api.Test
    @DisplayName("RN05: rejeita adicional que não está associado ao produto")
    void rejectsExtraNotAllowedForProduct() {
        // MOCK + STUB: a Fixture cria os mocks e simula comanda e produto válidos
        Fixture f = new Fixture();
        // STUB: sobrescreve a Fixture: o produto 7 não tem nenhum adicional associado
        when(f.productExtras.findActiveByProductId(7L)).thenReturn(List.of());

        // DRIVER: tenta criar o pedido com o adicional 9 e espera exceção
        assertThrows(ResponseStatusException.class,
                () -> f.service.create(f.request(f.extra((short) 1))));

        // VERIFICAÇÃO: o pedido não foi gravado
        verify(f.orders, never()).save(any(OrderEntity.class));
    }

    /** Fixture compartilhada: monta os mocks, os stubs padrão e os dados de teste de cada cenário. */
    private static final class Fixture {
        // MOCK: todos os repositórios usados pelo OrderService (sem banco); FCM e TabService abaixo também
        final OrderRepository orders = mock(OrderRepository.class);
        final TabRepository tabs = mock(TabRepository.class);
        final OrderItemRepository items = mock(OrderItemRepository.class);
        final ItemExtraRepository itemExtras = mock(ItemExtraRepository.class);
        final ProductRepository products = mock(ProductRepository.class);
        final ExtraRepository extras = mock(ExtraRepository.class);
        final ProductExtraRepository productExtras = mock(ProductExtraRepository.class);
        // DADOS DE TESTE: comanda 10, produto 7 (Poke) e adicional 9 (Abacate), entidades reais
        final TabEntity tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));
        final ProductEntity product = new ProductEntity("Poke", BigDecimal.TEN, null, null, null);
        final ExtraEntity extra = new ExtraEntity("Abacate", new BigDecimal("2.50"));
        // A unidade testada (OrderService real) recebe os mocks; FcmService e TabService também são mocks
        final OrderService service = new OrderService(orders, tabs, items, itemExtras, products,
                extras, productExtras, mock(FcmService.class), mock(TabService.class));

        Fixture() {
            tab.setId(10L);
            product.setId(7L);
            extra.setId(9L);
            // STUB: comanda 10 aberta, produto 7 disponível e adicional 9 associado ao produto 7
            when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
            when(products.findByIdAndDeletedAtIsNull(7L)).thenReturn(Optional.of(product));
            when(productExtras.findActiveByProductId(7L)).thenReturn(
                    List.of(new ProductExtraEntity(product, extra)));
        }

        void configureValidPersistence() {
            // STUB: save do pedido devolve o pedido 20, save do item devolve o próprio item e o adicional 9 existe
            OrderEntity saved = new OrderEntity(tab);
            saved.setId(20L);
            when(orders.save(any(OrderEntity.class))).thenReturn(saved);
            when(items.save(any(OrderItemEntity.class))).thenAnswer(call -> call.getArgument(0));
            when(items.findByOrderId(20L)).thenReturn(List.of());
            when(extras.findByIdAndDeletedAtIsNull(9L)).thenReturn(Optional.of(extra));
        }

        ItemExtraRequest extra(Short quantity) {
            // DADOS DE TESTE: pedido do adicional 9 com a quantidade informada
            ItemExtraRequest request = new ItemExtraRequest();
            request.setExtraId(9L);
            request.setQuantity(quantity);
            return request;
        }

        CreateOrderRequest request(ItemExtraRequest... extraRequests) {
            // DADOS DE TESTE: pedido da comanda 10 com 1 unidade do produto 7 e os adicionais recebidos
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
