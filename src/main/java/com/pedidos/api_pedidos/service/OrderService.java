package com.pedidos.api_pedidos.service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.HashSet;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.pedidos.api_pedidos.domain.entity.ExtraEntity;
import com.pedidos.api_pedidos.domain.entity.ItemExtraEntity;
import com.pedidos.api_pedidos.domain.entity.OrderEntity;
import com.pedidos.api_pedidos.domain.entity.OrderItemEntity;
import com.pedidos.api_pedidos.domain.entity.ProductEntity;
import com.pedidos.api_pedidos.domain.entity.TabEntity;
import com.pedidos.api_pedidos.domain.enums.OrderStatus;
import com.pedidos.api_pedidos.dto.extra.ExtraResponse;
import com.pedidos.api_pedidos.dto.order.CreateOrderRequest;
import com.pedidos.api_pedidos.dto.order.OrderRequest;
import com.pedidos.api_pedidos.dto.order.OrderResponse;
import com.pedidos.api_pedidos.dto.order_item.OrderItemRequest;
import com.pedidos.api_pedidos.dto.order_item.OrderItemResponse;
import com.pedidos.api_pedidos.dto.item_extra.ItemExtraRequest;
import com.pedidos.api_pedidos.repository.ExtraRepository;
import com.pedidos.api_pedidos.repository.ItemExtraRepository;
import com.pedidos.api_pedidos.repository.OrderItemRepository;
import com.pedidos.api_pedidos.repository.OrderRepository;
import com.pedidos.api_pedidos.repository.ProductExtraRepository;
import com.pedidos.api_pedidos.repository.ProductRepository;
import com.pedidos.api_pedidos.repository.TabRepository;

@Service
public class OrderService {

    private final OrderRepository repository;
    private final TabRepository tabRepository;
    private final OrderItemRepository orderItemRepository;
    private final ItemExtraRepository itemExtraRepository;
    private final ProductRepository productRepository;
    private final ExtraRepository extraRepository;
    private final ProductExtraRepository productExtraRepository;
    private final FcmService fcmService;
    private final TabService tabService;

    public OrderService(OrderRepository repository,
                        TabRepository tabRepository,
                        OrderItemRepository orderItemRepository,
                        ItemExtraRepository itemExtraRepository,
                        ProductRepository productRepository,
                        ExtraRepository extraRepository,
                        ProductExtraRepository productExtraRepository,
                        FcmService fcmService,
                        TabService tabService) {
        this.repository = repository;
        this.tabRepository = tabRepository;
        this.orderItemRepository = orderItemRepository;
        this.itemExtraRepository = itemExtraRepository;
        this.productRepository = productRepository;
        this.extraRepository = extraRepository;
        this.productExtraRepository = productExtraRepository;
        this.fcmService = fcmService;
        this.tabService = tabService;
    }

    /**
     * Retorna todos os pedidos de uma comanda, com seus itens e extras aninhados.
     */
    public List<OrderResponse> getTabOrders(Long tabId) {
        tabRepository.findById(tabId)
                .orElseThrow(() -> new RuntimeException("Tab not found"));

        return repository.findByTabId(tabId)
                .stream()
                .map(this::toDetailedResponse)
                .collect(Collectors.toList());
    }

    public Page<OrderResponse> getKitchenOrders(Boolean delivered, Pageable pageable) {
        return (delivered == null ? repository.findAll(pageable) : repository.findByDelivered(delivered, pageable))
                .map(this::toDetailedResponse);
    }

    @Transactional
    public OrderResponse markDelivered(Long id) {
        return transitionStatus(id, OrderStatus.DELIVERED);
    }

    @Transactional
    public OrderResponse transitionStatus(Long id, OrderStatus newStatus) {
        OrderEntity order = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new com.pedidos.api_pedidos.exception.ResourceNotFoundException("Pedido não encontrado: " + id));
        tabRepository.findByIdForUpdate(order.getTab().getId())
                .orElseThrow(() -> new com.pedidos.api_pedidos.exception.ResourceNotFoundException("Comanda não encontrada"));

        OrderStatus current = order.getStatus();
        boolean valid = (current == OrderStatus.RECEIVED &&
                (newStatus == OrderStatus.IN_PREPARATION || newStatus == OrderStatus.CANCELLED))
                || (current == OrderStatus.IN_PREPARATION &&
                (newStatus == OrderStatus.READY || newStatus == OrderStatus.CANCELLED))
                || (current == OrderStatus.READY && newStatus == OrderStatus.DELIVERED);
        if (!valid) {
            throw new com.pedidos.api_pedidos.exception.ConflictException(
                    "Transição de status inválida: " + current + " → " + newStatus);
        }

        order.setStatus(newStatus);
        order.setStatusUpdatedAt(java.time.Instant.now());
        if (newStatus == OrderStatus.DELIVERED) {
            order.setDelivered(true);
            order.setDeliveredAt(java.time.Instant.now());
        }
        if (newStatus == OrderStatus.CANCELLED) order.setCancelledAt(java.time.Instant.now());
        order = repository.save(order);
        List<OrderItemEntity> items = orderItemRepository.findByOrderId(id);
        items.forEach(item -> item.setStatus(newStatus));
        orderItemRepository.saveAll(items);
        if (order.getTab().getTable() != null) {
            fcmService.notifyTable(order.getTab().getTable().getId(), newStatus);
        }
        if (newStatus == OrderStatus.CANCELLED) tabService.recalculateTotalValue(order.getTab().getId());
        return toDetailedResponse(order);
    }
    
//     public void updateOrderStatus(Long orderId, UpdateOrderStatusRequest request) {
//         List<OrderItemEntity> items = orderItemRepository.findByOrderId(orderId);
//         if (items.isEmpty()) {
//             throw new RuntimeException("Order has no items");
//         }

//         OrderEntity order = repository.findById(orderId)
//                 .orElseThrow(() -> new RuntimeException("Order not found"));

//         OrderStatus newStatus = request.getStatus();

//         for (OrderItemEntity item : items) {
//             OrderStatus currentStatus = item.getStatus();

//             // Valida a sequência: RECEIVED → IN_PREPARATION → READY → DELIVERED
//             boolean validTransition = false;
//             if (currentStatus == OrderStatus.RECEIVED && newStatus == OrderStatus.IN_PREPARATION) {
//                 validTransition = true;
//             } else if (currentStatus == OrderStatus.IN_PREPARATION && newStatus == OrderStatus.READY) {
//                 validTransition = true;
//             } else if (currentStatus == OrderStatus.READY && newStatus == OrderStatus.DELIVERED) {
//                 validTransition = true;
//             }

//             if (!validTransition) {
//                 throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
//                         "Invalid order status transition from " + currentStatus + " to " + newStatus);
//             }

//             item.setStatus(newStatus);
//             orderItemRepository.save(item);
//         }

//         // Chama notifyTable com o tableId
//         Long tableId = order.getTab() != null ? order.getTab().getTable().getId() : null;
//         if (tableId != null) {
//             fcmService.notifyTable(tableId, newStatus);
//         }
//     }

    public void deleteOrder(Long orderId) {
        transitionStatus(orderId, OrderStatus.CANCELLED);
    }

    // ── Cria pedido com itens e extras ────────────────────────────────────────

    @Transactional
    public OrderResponse create(CreateOrderRequest request) {
        if (request == null || request.getTabId() == null || request.getItems() == null || request.getItems().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Order must contain items and tabId");
        }
        String requestId = request.getClientRequestId();
        if (requestId != null) {
            if (requestId.isBlank() || requestId.length() > 64) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Invalid clientRequestId");
            }
            var existing = repository.findByClientRequestId(requestId);
            if (existing.isPresent()) {
                if (!request.getTabId().equals(existing.get().getTab().getId())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "clientRequestId belongs to another tab");
                }
                return toDetailedResponse(existing.get());
            }
        }
        // Serialize order creation for a tab so concurrent requests cannot bypass
        // per-order product quantity checks or race the tab total recalculation.
        TabEntity tab = tabRepository.findByIdForUpdate(request.getTabId())
                .orElseThrow(() -> new RuntimeException("Tab not found"));

        if (Boolean.TRUE.equals(tab.getClosed())) {
            throw new RuntimeException("Cannot add orders to a closed tab");
        }

        List<OrderItemRequest> itemRequests = request.getItems();
        java.util.Map<Long, Integer> quantityByProduct = new java.util.HashMap<>();
        for (OrderItemRequest itemReq : itemRequests) {
            if (itemReq == null || itemReq.getProductId() == null || itemReq.getQuantity() == null
                    || itemReq.getQuantity() < 1 || itemReq.getQuantity() > 30) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "A quantidade do produto deve estar entre 1 e 30");
            }
            int totalQuantity = quantityByProduct.merge(itemReq.getProductId(), (int) itemReq.getQuantity(), Integer::sum);
            if (totalQuantity > 30) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "O produto " + itemReq.getProductId() + " excede o limite de 30 unidades por pedido");
            }
            if (itemReq.getObservation() != null && itemReq.getObservation().length() > 140) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Observation exceeds 140 characters");
            }
            ProductEntity product = productRepository.findByIdAndDeletedAtIsNull(itemReq.getProductId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Product not found"));
            if (!Boolean.TRUE.equals(product.getAvailable())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Product unavailable: " + product.getId());
            }
            List<ItemExtraRequest> requestedExtras = itemReq.getExtras();
            if (requestedExtras != null && !requestedExtras.isEmpty()) {
                Set<Long> requestedIds = new HashSet<>();
                for (ItemExtraRequest requestedExtra : requestedExtras) {
                    if (requestedExtra == null || requestedExtra.getExtraId() == null || requestedExtra.getQuantity() == null
                            || requestedExtra.getQuantity() < 1 || requestedExtra.getQuantity() > 3
                            || !requestedIds.add(requestedExtra.getExtraId())) {
                        throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                                "Cada adicional deve ter extraId único e quantity entre 1 e 3");
                    }
                }
                Set<Long> allowed = productExtraRepository.findActiveByProductId(product.getId()).stream()
                        .map(pe -> pe.getExtra().getId()).collect(Collectors.toSet());
                if (!allowed.containsAll(requestedIds)) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Invalid extras for product");
                }
            }
        }

        OrderEntity newOrder = new OrderEntity(tab);
        newOrder.setClientRequestId(requestId);
        OrderEntity order = repository.save(newOrder);
        for (OrderItemRequest itemReq : itemRequests) {
                ProductEntity product = productRepository.findByIdAndDeletedAtIsNull(itemReq.getProductId()).orElseThrow();

                OrderItemEntity item = new OrderItemEntity(
                        product, order, itemReq.getQuantity(),
                        itemReq.getObservation(), product.getPrice());
                item = orderItemRepository.save(item);

                List<ItemExtraRequest> requestedExtras = itemReq.getExtras();
                if (requestedExtras != null && !requestedExtras.isEmpty()) {
                    for (ItemExtraRequest requestedExtra : requestedExtras) {
                        ExtraEntity extra = extraRepository.findByIdAndDeletedAtIsNull(requestedExtra.getExtraId())
                                .orElseThrow(() -> new RuntimeException("Extra not found: " + requestedExtra.getExtraId()));
                        ItemExtraEntity itemExtra = new ItemExtraEntity(item, extra, requestedExtra.getQuantity());
                        itemExtraRepository.save(itemExtra);
                    }
                }
            }
        tabService.recalculateTotalValue(tab.getId());
        fcmService.notifyKitchen(order.getId());
        fcmService.notifyWaiter(tab.getId());

        return toDetailedResponse(order);
    }

    // ── CRUD padrão (legado) ──────────────────────────────────────────────────

    public OrderResponse create(OrderRequest request) {
        TabEntity tab = tabRepository.findById(request.getTabId())
                .orElseThrow(() -> new RuntimeException("Tab not found"));

        if (Boolean.TRUE.equals(tab.getClosed())) {
            throw new RuntimeException("Cannot add orders to a closed tab");
        }

        OrderEntity entity = new OrderEntity(tab);
        entity = repository.save(entity);

        return toDetailedResponse(entity);
    }

    public OrderResponse update(Long id, OrderRequest request) {
        OrderEntity entity = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("Order not found"));

        TabEntity tab = tabRepository.findById(request.getTabId())
                .orElseThrow(() -> new RuntimeException("Tab not found"));

        entity.setTab(tab);
        entity = repository.save(entity);

        return toDetailedResponse(entity);
    }

    public List<OrderResponse> getAll() {
        return repository.findAll()
                .stream()
                .map(this::toDetailedResponse)
                .collect(Collectors.toList());
    }

    public OrderResponse getById(Long id) {
        OrderEntity entity = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("Order not found"));
        return toDetailedResponse(entity);
    }

    public void delete(Long id) {
        transitionStatus(id, OrderStatus.CANCELLED);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private OrderResponse toDetailedResponse(OrderEntity order) {
        List<OrderItemResponse> items = orderItemRepository.findByOrderId(order.getId())
                .stream()
                .map(item -> {
                    List<ExtraResponse> extras = itemExtraRepository.findByOrderItemId(item.getId())
                            .stream()
                            .map(ie -> new ExtraResponse(
                                    ie.getExtra().getId(),
                                    ie.getExtra().getName(),
                                    ie.getUnitPriceSnapshot() != null ? ie.getUnitPriceSnapshot() : ie.getExtra().getPrice(),
                                    ie.getQuantity(),
                                    ie.getExtra().getCreatedAt(), ie.getExtra().getCreatedBy(),
                                    ie.getExtra().getUpdatedAt(), ie.getExtra().getUpdatedBy(),
                                    ie.getExtra().getDeletedAt(), ie.getExtra().getDeletedBy()))
                            .collect(Collectors.toList());

                    String productName = item.getProduct() != null ? item.getProduct().getName() : null;
                    String productImage = item.getProduct() != null ? item.getProduct().getImage() : null;
                    Long productId = item.getProduct() != null ? item.getProduct().getId() : null;

                    return new OrderItemResponse(
                            item.getId(), productId, productName, productImage,
                            order.getId(), item.getQuantity(),
                            item.getObservation(), item.getUnitPriceSnapshot(),
                            item.getStatus(), extras, item.getCreatedAt());
                })
                .collect(Collectors.toList());

        Long tabId = order.getTab() != null ? order.getTab().getId() : null;
        TabEntity tab = order.getTab();
        String tableCode = tab != null && tab.getTable() != null ? tab.getTable().getCode() : null;
        OrderResponse response = new OrderResponse(order.getId(), tabId, items, order.getCreatedAt(),
                order.getDelivered(), order.getDeliveredAt(), tableCode,
                tab != null ? tab.getClosed() : null, order.getStatus(),
                tab != null ? tab.getSubtotal() : null, tab != null ? tab.getServiceFeeRate() : null,
                tab != null ? tab.getServiceFeeAmount() : null, tab != null ? tab.getDiscountBase() : null,
                tab != null ? tab.getDiscountRate() : null, tab != null ? tab.getDiscountAmount() : null,
                tab != null ? tab.getTotalValue() : null);
        response.setTableNumber(tab != null && tab.getTable() != null ? tab.getTable().getNumber() : null);
        return response;
    }
}
