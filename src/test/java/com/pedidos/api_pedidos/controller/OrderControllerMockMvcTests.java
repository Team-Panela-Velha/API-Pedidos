package com.pedidos.api_pedidos.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.data.domain.Pageable;

import com.pedidos.api_pedidos.domain.enums.OrderStatus;
import com.pedidos.api_pedidos.dto.order.CreateOrderRequest;
import com.pedidos.api_pedidos.dto.order.OrderResponse;
import com.pedidos.api_pedidos.exception.ConflictException;
import com.pedidos.api_pedidos.exception.GlobalExceptionHandler;
import com.pedidos.api_pedidos.exception.ResourceNotFoundException;
import com.pedidos.api_pedidos.service.OrderService;

/** Standalone MockMvc tests keep HTTP behavior isolated from the local database and security setup. */
class OrderControllerMockMvcTests {
    private OrderService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        service = org.mockito.Mockito.mock(OrderService.class);
        mvc = MockMvcBuilders.standaloneSetup(new OrderController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("CV18: POST cria pedido e retorna o status recebido")
    void createsOrderOverHttp() throws Exception {
        when(service.create(any(CreateOrderRequest.class)))
                .thenReturn(new OrderResponse(8L, 3L, List.of(), null, false, null,
                        "A1", false, OrderStatus.RECEIVED));

        mvc.perform(post("/orders")
                        .contentType("application/json")
                        .content("{\"tabId\":3,\"items\":[{\"productId\":5,\"quantity\":1}] }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(8))
                .andExpect(jsonPath("$.tabId").value(3))
                .andExpect(jsonPath("$.status").value("RECEIVED"));
    }

    @Test
    @DisplayName("CV20: pedido inexistente é convertido em HTTP 404")
    void mapsNotFoundToHttp404() throws Exception {
        when(service.getById(404L)).thenThrow(new ResourceNotFoundException("Pedido não encontrado: 404"));

        mvc.perform(get("/orders/404"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("CV20/CV21: transição inválida é convertida em HTTP 409")
    void mapsInvalidTransitionToHttp409() throws Exception {
        when(service.transitionStatus(8L, OrderStatus.DELIVERED))
                .thenThrow(new ConflictException("Transição inválida"));

        mvc.perform(patch("/orders/8/status")
                        .contentType("application/json")
                        .content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("CV21: status ausente é rejeitado sem chamar o serviço")
    void rejectsMissingStatus() throws Exception {
        mvc.perform(patch("/orders/8/status")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isUnprocessableEntity());

        verify(service, never()).transitionStatus(any(), any());
    }

    @org.junit.jupiter.api.Test
    @DisplayName("CV19: endpoint de cozinha rejeita filtro fora do contrato")
    void kitchenRejectsUnknownFilter() throws Exception {
        mvc.perform(get("/orders/kitchen").param("delivered", "pending"))
                .andExpect(status().isUnprocessableEntity());

        verify(service, never()).getKitchenOrders(any(), any(Pageable.class));
    }

}
