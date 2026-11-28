package com.pedidos.api_pedidos.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.pedidos.api_pedidos.domain.entity.CategoryEntity;
import com.pedidos.api_pedidos.domain.entity.ExtraEntity;
import com.pedidos.api_pedidos.domain.entity.ProductEntity;
import com.pedidos.api_pedidos.domain.entity.ProductExtraEntity;
import com.pedidos.api_pedidos.repository.*;

class ExtraAndProductExtraUnitTests {
    @Test void extraCrudAndDeleteConflictBranches() {
        ExtraRepository repo = mock(ExtraRepository.class);
        AuditService audit = mock(AuditService.class);
        ExtraService service = new ExtraService(repo, audit);
        ExtraEntity extra = new ExtraEntity("Abacate", new BigDecimal("3.00"));
        extra.setId(3L);
        when(repo.save(any())).thenReturn(extra);
        assertThat(service.create(extraRequest()).getId()).isEqualTo(3L);
        when(repo.findAllByDeletedAtIsNull()).thenReturn(List.of(extra));
        assertThat(service.getAll()).hasSize(1);
        when(repo.findByIdAndDeletedAtIsNull(3L)).thenReturn(Optional.of(extra));
        when(repo.isExtraInOpenTab(3L)).thenReturn(true);
        assertThatThrownBy(() -> service.delete(3L)).isInstanceOf(com.pedidos.api_pedidos.exception.ConflictException.class);
        when(repo.isExtraInOpenTab(3L)).thenReturn(false);
        when(audit.currentUserId()).thenReturn(5L);
        service.delete(3L);
        assertThat(extra.getDeletedBy()).isEqualTo(5L);
        verify(repo, atLeastOnce()).save(extra);
    }

    @Test void productExtraMapsAndRejectsMissingProduct() {
        ProductExtraRepository repo = mock(ProductExtraRepository.class);
        ProductRepository products = mock(ProductRepository.class);
        ExtraRepository extras = mock(ExtraRepository.class);
        ProductExtraService service = new ProductExtraService(repo, products, extras);
        CategoryEntity category = new CategoryEntity("Pokes", null);
        ProductEntity product = new ProductEntity("Bowl", BigDecimal.TEN, null, null, category);
        product.setId(1L);
        ExtraEntity extra = new ExtraEntity("Avocado", BigDecimal.ONE);
        extra.setId(2L);
        ProductExtraEntity link = new ProductExtraEntity(product, extra);
        when(products.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(product));
        when(repo.findActiveByProductId(1L)).thenReturn(List.of(link));
        assertThat(service.getProductExtras(1L)).hasSize(1);
        when(products.findByIdAndDeletedAtIsNull(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getProductExtras(99L)).isInstanceOf(RuntimeException.class);
        when(repo.findAllActive()).thenReturn(List.of(link));
        assertThat(service.getAll()).hasSize(1);
        when(repo.findById(8L)).thenReturn(Optional.of(link));
        assertThat(service.getById(8L).getExtraId()).isEqualTo(2L);
        service.delete(8L);
        verify(repo).deleteById(8L);
    }

    private com.pedidos.api_pedidos.dto.extra.ExtraRequest extraRequest() {
        var request = new com.pedidos.api_pedidos.dto.extra.ExtraRequest();
        request.setName("Abacate"); request.setPrice(new BigDecimal("3.00")); return request;
    }
}
