package com.pedidos.api_pedidos.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import com.pedidos.api_pedidos.exception.GlobalExceptionHandler;
import com.pedidos.api_pedidos.exception.ResourceNotFoundException;
import com.pedidos.api_pedidos.service.OrderService;

/*
 * Testes da camada HTTP do controlador de pedidos.
 *
 * Classe testada: OrderController (com o GlobalExceptionHandler real convertendo exceções em status HTTP).
 *
 * Regras de negócio RN01–RN06: nenhuma é coberta aqui, pois elas ficam no OrderService (testado em
 * OrderCreationTests e OrderExtraQuantityTests). Este arquivo verifica o contrato HTTP: rota, JSON de
 * resposta, conversão de "não encontrado" em 404 e rejeição (422) de filtro inválido na rota da cozinha.
 *
 * Legenda dos dublês de teste usados nos comentários:
 *  - MOCK = objeto falso do Mockito que substitui uma dependência (repositório/serviço) para isolar
 *    a classe testada, sem banco;
 *  - STUB = resposta pré-programada de um mock (when(...).thenReturn(...));
 *  - DRIVER = o próprio método de teste, que chama a unidade testada e verifica o resultado.
 *    Aqui o MockMvc montado com standaloneSetup também atua como driver: simula requisições HTTP
 *    ao controlador sem subir o servidor, o banco nem a configuração de segurança.
 */
/** Standalone MockMvc tests keep HTTP behavior isolated from the local database and security setup. */
class OrderControllerMockMvcTests {
    private OrderService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        // MOCK: o OrderService é substituído para testar só o controlador, sem regras de negócio nem banco
        service = org.mockito.Mockito.mock(OrderService.class);
        // DRIVER: MockMvc standaloneSetup simula as requisições HTTP sem iniciar o servidor
        mvc = MockMvcBuilders.standaloneSetup(new OrderController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("CV18: POST cria pedido e retorna o status recebido")
    void createsOrderOverHttp() throws Exception {
        // STUB: o serviço cria com sucesso o pedido 8 da comanda 3, com status RECEIVED
        when(service.create(any(CreateOrderRequest.class)))
                .thenReturn(new OrderResponse(8L, 3L, List.of(), null, false, null,
                        "A1", false, OrderStatus.RECEIVED));

        // DRIVER: envia POST /orders com o JSON do pedido pelo MockMvc
        mvc.perform(post("/orders")
                        .contentType("application/json")
                        .content("{\"tabId\":3,\"items\":[{\"productId\":5,\"quantity\":1}] }"))
                // VERIFICAÇÃO: HTTP 200 e JSON com id 8, tabId 3 e status RECEIVED
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(8))
                .andExpect(jsonPath("$.tabId").value(3))
                .andExpect(jsonPath("$.status").value("RECEIVED"));
    }

    @Test
    @DisplayName("CV20: pedido inexistente é convertido em HTTP 404")
    void mapsNotFoundToHttp404() throws Exception {
        // STUB: o pedido 404 não existe; o serviço lança ResourceNotFoundException
        when(service.getById(404L)).thenThrow(new ResourceNotFoundException("Pedido não encontrado: 404"));

        // DRIVER: envia GET /orders/404 pelo MockMvc
        mvc.perform(get("/orders/404"))
                // VERIFICAÇÃO: o GlobalExceptionHandler converte a exceção em HTTP 404
                .andExpect(status().isNotFound());
    }

    @org.junit.jupiter.api.Test
    @DisplayName("CV19: endpoint de cozinha rejeita filtro fora do contrato")
    void kitchenRejectsUnknownFilter() throws Exception {
        // DRIVER: envia GET /orders/kitchen com delivered=pending (valor fora do contrato); sem stub
        mvc.perform(get("/orders/kitchen").param("delivered", "pending"))
                // VERIFICAÇÃO: HTTP 422
                .andExpect(status().isUnprocessableEntity());

        // VERIFICAÇÃO: o mock do serviço nunca foi chamado, a requisição parou no controlador
        verify(service, never()).getKitchenOrders(any(), any(Pageable.class));
    }

}
