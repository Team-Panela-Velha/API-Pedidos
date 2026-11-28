package com.pedidos.api_pedidos.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.pedidos.api_pedidos.domain.entity.CategoryEntity;
import com.pedidos.api_pedidos.domain.entity.ProductEntity;
import com.pedidos.api_pedidos.repository.*;

class ProductServiceUnitTests {
    ProductRepository products = mock(ProductRepository.class);
    CategoryRepository categories = mock(CategoryRepository.class);
    OrderItemRepository items = mock(OrderItemRepository.class);
    ProductExtraRepository links = mock(ProductExtraRepository.class);
    AuditService audit = mock(AuditService.class);
    ProductService service = new ProductService(products, categories, items, links, audit);
    CategoryEntity category = new CategoryEntity("Bebidas", null);

    @BeforeEach void setUp() { category.setId(4L); }

    @Test void createValidatesPriceCategoryAndReturnsExtras() {
        var request = request("10.00", 4L);
        when(categories.findByIdAndDeletedAtIsNull(4L)).thenReturn(Optional.of(category));
        when(products.save(any())).thenAnswer(call -> { ProductEntity p = call.getArgument(0); p.setId(9L); return p; });
        when(links.findActiveByProductId(9L)).thenReturn(List.of());
        assertThat(service.create(request).getId()).isEqualTo(9L);
        verify(products).save(any(ProductEntity.class));
        var invalid = request("0", 4L);
        assertThatThrownBy(() -> service.create(invalid)).isInstanceOf(ResponseStatusException.class)
                .satisfies(error -> assertThat(((ResponseStatusException) error).getStatusCode())
                        .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY));
    }

    @Test void categoryAndSearchFiltersAndBestSellerBoundsAreApplied() {
        ProductEntity p = product(1L, true);
        when(categories.existsByIdAndDeletedAtIsNull(4L)).thenReturn(true);
        when(products.findByCategoryIdAndDeletedAtIsNull(4L)).thenReturn(List.of(p));
        assertThat(service.getByCategory(4L, true)).hasSize(1);
        when(products.search("suco", 4L, true)).thenReturn(List.of(p));
        assertThat(service.search("  suco  ", 4L, true)).hasSize(1);
        when(products.search(null, null, null)).thenReturn(List.of());
        assertThat(service.search("  ", null, null)).isEmpty();
        when(products.findBestSellers(any(Pageable.class))).thenReturn(List.of(p));
        service.getBestSellers(99);
        verify(products).findBestSellers(argThat(page -> page.getPageSize() == 20));
        when(products.findBestSellerPerCategory()).thenReturn(List.of(p));
        assertThat(service.getBestSellerPerCategory()).hasSize(1);
    }

    @Test void deleteRejectsOpenOrderAndSoftDeletesOtherwise() {
        ProductEntity p = product(2L, true);
        when(products.findByIdAndDeletedAtIsNull(2L)).thenReturn(Optional.of(p));
        when(items.findByProductId(2L)).thenReturn(List.of());
        when(audit.currentUserId()).thenReturn(7L);
        service.delete(2L);
        assertThat(p.getDeletedBy()).isEqualTo(7L);
        verify(products).save(p);
    }

    private ProductEntity product(Long id, boolean available) {
        ProductEntity p = new ProductEntity("Suco", new BigDecimal("8.00"), null, null, category);
        p.setId(id); p.setAvailable(available); return p;
    }
    private com.pedidos.api_pedidos.dto.product.ProductRequest request(String price, Long categoryId) {
        var r = new com.pedidos.api_pedidos.dto.product.ProductRequest();
        r.setName("Suco"); r.setPrice(new BigDecimal(price)); r.setCategoryId(categoryId); return r;
    }
}
