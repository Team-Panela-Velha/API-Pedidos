package com.pedidos.api_pedidos.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.pedidos.api_pedidos.domain.entity.TabEntity;
import com.pedidos.api_pedidos.domain.entity.TableEntity;
import com.pedidos.api_pedidos.domain.enums.TabStatus;
import com.pedidos.api_pedidos.dto.tab.StartTabRequest;
import com.pedidos.api_pedidos.exception.ConflictException;
import com.pedidos.api_pedidos.exception.ResourceNotFoundException;
import com.pedidos.api_pedidos.repository.ItemExtraRepository;
import com.pedidos.api_pedidos.repository.OrderItemRepository;
import com.pedidos.api_pedidos.repository.OrderRepository;
import com.pedidos.api_pedidos.repository.TabRepository;
import com.pedidos.api_pedidos.repository.TableRepository;
import com.pedidos.api_pedidos.repository.UserRepository;

/** Unit tests for the command lifecycle (RN05 and RN06). Repositories are Mockito test doubles. */
class TabServiceLifecycleTests {

    private TabRepository tabs;
    private TableRepository tables;
    private OrderRepository orders;
    private TabService service;

    @BeforeEach
    void setUp() {
        tabs = mock(TabRepository.class);
        tables = mock(TableRepository.class);
        orders = mock(OrderRepository.class);
        service = new TabService(tabs, tables, orders,
                mock(OrderItemRepository.class), mock(ItemExtraRepository.class),
                mock(UserRepository.class), () -> Optional.empty());
    }

    @Test
    @DisplayName("RN05: nova comanda é criada ABERTA e vinculada à mesa")
    void startsTabInOpenState() {
        TableEntity table = table("A1", 1L);
        when(tables.findByCodeAndDeletedAtIsNull("A1")).thenReturn(Optional.of(table));
        when(tabs.findByTableIdAndClosedFalse(1L)).thenReturn(Optional.empty());
        when(tabs.save(any(TabEntity.class))).thenAnswer(invocation -> {
            TabEntity saved = invocation.getArgument(0);
            saved.setId(100L);
            return saved;
        });

        var response = service.startTab(startRequest("A1"));

        assertEquals(100L, response.getId());
        assertFalse(response.getClosed());
        assertEquals(0, BigDecimal.ZERO.compareTo(response.getTotalValue()));

        ArgumentCaptor<TabEntity> captor = ArgumentCaptor.forClass(TabEntity.class);
        verify(tabs).save(captor.capture());
        assertEquals(TabStatus.OPEN, captor.getValue().getStatus());
        assertFalse(captor.getValue().getClosed());
        assertEquals(table, captor.getValue().getTable());
    }

    @Test
    @DisplayName("RN05: não permite abrir outra comanda para uma mesa que já possui comanda aberta")
    void rejectsSecondOpenTabForSameTable() {
        TableEntity table = table("A1", 1L);
        TabEntity existing = new TabEntity(BigDecimal.ZERO, table);
        existing.setId(99L);
        when(tables.findByCodeAndDeletedAtIsNull("A1")).thenReturn(Optional.of(table));
        when(tabs.findByTableIdAndClosedFalse(1L)).thenReturn(Optional.of(existing));

        assertThrows(ConflictException.class, () -> service.startTab(startRequest("A1")));
        verify(tabs, never()).save(any(TabEntity.class));
    }

    @Test
    @DisplayName("RN05: não abre comanda quando a mesa não existe")
    void rejectsStartForUnknownTable() {
        when(tables.findByCodeAndDeletedAtIsNull("Z9")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.startTab(startRequest("Z9")));
        verify(tabs, never()).save(any(TabEntity.class));
    }

    @Test
    @DisplayName("RN06: bloqueia o fechamento enquanto existir pedido não entregue")
    void blocksClosingWhileAnOrderIsPending() {
        TabEntity tab = openTab(10L);
        when(tabs.findByIdForUpdate(10L)).thenReturn(Optional.of(tab));
        when(orders.countByTabIdAndDeliveredFalse(10L)).thenReturn(1L);

        assertThrows(ConflictException.class, () -> service.closeTab(10L));

        assertFalse(tab.getClosed());
        assertEquals(TabStatus.OPEN, tab.getStatus());
        verify(tabs, never()).save(any(TabEntity.class));
    }

    @Test
    @DisplayName("RN05/CT04: permite fechar comanda vazia, mantendo total zerado")
    void closesEmptyTabWithZeroTotal() {
        TabEntity tab = openTab(11L);
        when(tabs.findByIdForUpdate(11L)).thenReturn(Optional.of(tab));
        when(orders.countByTabIdAndDeliveredFalse(11L)).thenReturn(0L);
        when(tabs.save(any(TabEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.closeTab(11L);

        assertTrue(tab.getClosed());
        assertEquals(TabStatus.CLOSED, tab.getStatus());
        assertNotNull(tab.getClosedAt());
        assertEquals(0, BigDecimal.ZERO.compareTo(response.getTotalValue()));
        assertTrue(response.getClosed());
        verify(tabs).save(tab);
    }

    @Test
    @DisplayName("RN05: não permite fechar uma comanda que já está fechada")
    void rejectsClosingAlreadyClosedTab() {
        TabEntity tab = openTab(12L);
        tab.setClosed(true);
        tab.setStatus(TabStatus.CLOSED);
        when(tabs.findByIdForUpdate(12L)).thenReturn(Optional.of(tab));

        assertThrows(ConflictException.class, () -> service.closeTab(12L));

        verify(orders, never()).countByTabIdAndDeliveredFalse(12L);
        verify(tabs, never()).save(any(TabEntity.class));
    }

    @Test
    @DisplayName("RN05: informa erro ao tentar fechar comanda inexistente")
    void rejectsClosingUnknownTab() {
        when(tabs.findByIdForUpdate(404L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.closeTab(404L));
        verify(tabs, never()).save(any(TabEntity.class));
    }

    private static TableEntity table(String code, Long id) {
        TableEntity table = new TableEntity(code);
        table.setId(id);
        return table;
    }

    private static TabEntity openTab(Long id) {
        TabEntity tab = new TabEntity(BigDecimal.ZERO, table("A1", 1L));
        tab.setId(id);
        return tab;
    }

    private static StartTabRequest startRequest(String tableCode) {
        StartTabRequest request = new StartTabRequest();
        request.setTableCode(tableCode);
        return request;
    }

}
