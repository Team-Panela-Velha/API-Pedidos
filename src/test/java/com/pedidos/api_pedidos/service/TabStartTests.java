package com.pedidos.api_pedidos.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.pedidos.api_pedidos.domain.entity.TabEntity;
import com.pedidos.api_pedidos.domain.entity.TableEntity;
import com.pedidos.api_pedidos.domain.enums.TabStatus;
import com.pedidos.api_pedidos.dto.tab.StartTabRequest;
import com.pedidos.api_pedidos.dto.tab.TabResponse;
import com.pedidos.api_pedidos.exception.ConflictException;
import com.pedidos.api_pedidos.exception.ResourceNotFoundException;
import com.pedidos.api_pedidos.repository.ItemExtraRepository;
import com.pedidos.api_pedidos.repository.OrderItemRepository;
import com.pedidos.api_pedidos.repository.OrderRepository;
import com.pedidos.api_pedidos.repository.TabRepository;
import com.pedidos.api_pedidos.repository.TableRepository;
import com.pedidos.api_pedidos.repository.UserRepository;

/**
 * Testes da abertura de comanda (passos 1 e 2 do caso de uso "Abrir Comanda e Fazer Pedido").
 *
 * Classe testada: TabService.startTab.
 * Regra de negócio coberta: RN05 (toda comanda inicia com o status ABERTA).
 * Validações extras: mesa inexistente e mesa que já tem comanda aberta.
 *
 * Legenda dos dublês de teste:
 *  - MOCK = objeto falso do Mockito que substitui uma dependência (repositório) para isolar a classe testada, sem banco;
 *  - STUB = resposta pré-programada de um mock (when(...).thenReturn(...));
 *  - DRIVER = o próprio método de teste, que chama a unidade testada e verifica o resultado.
 */
class TabStartTests {
    private TabRepository tabs;
    private TableRepository tables;
    private TabService service;
    private TableEntity table;

    @BeforeEach
    void setUp() {
        // MOCK: repositórios de comanda e de mesa substituídos para testar o TabService sem banco
        tabs = mock(TabRepository.class);
        tables = mock(TableRepository.class);
        // MOCK + STUB manual: a lambda faz o papel do AuditorAware, sem usuário logado
        service = new TabService(tabs, tables, mock(OrderRepository.class), mock(OrderItemRepository.class),
                mock(ItemExtraRepository.class), mock(UserRepository.class), () -> Optional.empty());
        // DADOS DE TESTE: mesa de código ABC123 com id 7
        table = new TableEntity("ABC123");
        table.setId(7L);
    }

    private StartTabRequest request(String code) {
        StartTabRequest request = new StartTabRequest();
        request.setTableCode(code);
        return request;
    }

    @Test
    void startingTabCreatesOpenTabWithZeroTotal() {
        // STUB: a mesa ABC123 existe e não tem comanda aberta
        when(tables.findByCodeAndDeletedAtIsNull("ABC123")).thenReturn(Optional.of(table));
        when(tabs.findByTableIdAndClosedFalse(7L)).thenReturn(Optional.empty());
        // STUB: o save devolve a própria comanda recebida, já com id 1
        when(tabs.save(any(TabEntity.class))).thenAnswer(call -> {
            TabEntity saved = call.getArgument(0);
            saved.setId(1L);
            return saved;
        });

        // DRIVER: o cliente abre a comanda pelo código da mesa
        TabResponse response = service.startTab(request("ABC123"));

        // VERIFICAÇÃO: RN05, comanda criada ABERTA (closed = false, status OPEN) e com total zero
        assertEquals(Boolean.FALSE, response.getClosed());
        assertEquals(0, BigDecimal.ZERO.compareTo(response.getTotalValue()));
        verify(tabs).save(org.mockito.ArgumentMatchers.argThat(tab -> tab.getStatus() == TabStatus.OPEN));
    }

    @Test
    void startingTabOnTableWithOpenTabIsRejected() {
        // STUB: a mesa ABC123 já tem a comanda 5 aberta
        TabEntity open = new TabEntity(BigDecimal.ZERO, table);
        open.setId(5L);
        when(tables.findByCodeAndDeletedAtIsNull("ABC123")).thenReturn(Optional.of(table));
        when(tabs.findByTableIdAndClosedFalse(7L)).thenReturn(Optional.of(open));

        // DRIVER + VERIFICAÇÃO: abrir outra comanda na mesma mesa lança ConflictException e nada é salvo
        assertThrows(ConflictException.class, () -> service.startTab(request("ABC123")));
        verify(tabs, never()).save(any());
    }

    @Test
    void startingTabWithUnknownTableCodeIsRejected() {
        // STUB: nenhuma mesa tem o código XXX999
        when(tables.findByCodeAndDeletedAtIsNull("XXX999")).thenReturn(Optional.empty());

        // DRIVER + VERIFICAÇÃO: código inválido lança ResourceNotFoundException e nada é salvo
        assertThrows(ResourceNotFoundException.class, () -> service.startTab(request("XXX999")));
        verify(tabs, never()).save(any());
    }
}
