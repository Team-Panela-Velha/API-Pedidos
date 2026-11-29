package com.pedidos.api_pedidos.domain.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pedidos.api_pedidos.domain.enums.TabStatus;

class TabEntityTests {

    @Test
    @DisplayName("RN05: comanda recém-criada inicia aberta e com valores zerados")
    void newTabStartsOpenWithZeroAmounts() {
        TabEntity tab = new TabEntity(BigDecimal.ZERO, new TableEntity("A1"));

        assertEquals(TabStatus.OPEN, tab.getStatus());
        assertFalse(tab.getClosed());
        assertEquals(0, BigDecimal.ZERO.compareTo(tab.getTotalValue()));
        assertEquals(0, BigDecimal.ZERO.compareTo(tab.getSubtotal()));
        assertEquals(0, BigDecimal.ZERO.compareTo(tab.getServiceFeeAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(tab.getDiscountAmount()));
    }
}
