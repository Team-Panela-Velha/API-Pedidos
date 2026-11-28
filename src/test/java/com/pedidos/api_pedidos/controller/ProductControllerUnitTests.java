package com.pedidos.api_pedidos.controller;

import static org.mockito.Mockito.*;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.pedidos.api_pedidos.dto.product.ProductRequest;
import com.pedidos.api_pedidos.service.ProductService;

class ProductControllerUnitTests {
    @Test void delegatesProductEndpointsToService() {
        ProductService service = mock(ProductService.class);
        ProductController controller = new ProductController(service);
        ProductRequest request = new ProductRequest();

        controller.create(request);
        controller.update(3L, request);
        controller.getAll(true);
        controller.getByCategory(4L, false);
        controller.search("poke", 4L, true);
        controller.getById(5L);
        controller.delete(6L);

        verify(service).create(request);
        verify(service).update(3L, request);
        verify(service).getAll(true);
        verify(service).getByCategory(4L, false);
        verify(service).search("poke", 4L, true);
        verify(service).getById(5L);
        verify(service).delete(6L);
    }
}
