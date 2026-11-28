package com.pedidos.api_pedidos.service;

import org.springframework.stereotype.Service;

import com.pedidos.api_pedidos.domain.entity.OrderEntity;
import com.pedidos.api_pedidos.domain.entity.OrderItemEntity;
import com.pedidos.api_pedidos.domain.entity.ProductEntity;
import com.pedidos.api_pedidos.domain.entity.ItemExtraEntity;
import com.pedidos.api_pedidos.domain.entity.ExtraEntity;
import com.pedidos.api_pedidos.dto.extra.ExtraResponse;
import com.pedidos.api_pedidos.dto.order_item.OrderItemRequest;
import com.pedidos.api_pedidos.dto.order_item.OrderItemResponse;
import com.pedidos.api_pedidos.repository.ItemExtraRepository;
import com.pedidos.api_pedidos.repository.OrderItemRepository;
import com.pedidos.api_pedidos.repository.OrderRepository;
import com.pedidos.api_pedidos.repository.ProductRepository;
import com.pedidos.api_pedidos.repository.TabRepository;
import com.pedidos.api_pedidos.repository.ExtraRepository;
import com.pedidos.api_pedidos.repository.ProductExtraRepository;
import com.pedidos.api_pedidos.dto.item_extra.ItemExtraRequest;
import com.pedidos.api_pedidos.domain.enums.OrderStatus;
import com.pedidos.api_pedidos.exception.ConflictException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class OrderItemService {

    private final OrderItemRepository repository;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final ItemExtraRepository itemExtraRepository;
    private final TabRepository tabRepository;
    private final TabService tabService;
    private final ExtraRepository extraRepository;
    private final ProductExtraRepository productExtraRepository;

    public OrderItemService(OrderItemRepository repository,
                            OrderRepository orderRepository,
                            ProductRepository productRepository,
                            ItemExtraRepository itemExtraRepository,
                            TabRepository tabRepository,
                            TabService tabService,
                            ExtraRepository extraRepository,
                            ProductExtraRepository productExtraRepository) {
        this.repository = repository;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.itemExtraRepository = itemExtraRepository;
        this.tabRepository = tabRepository;
        this.tabService = tabService;
        this.extraRepository = extraRepository;
        this.productExtraRepository = productExtraRepository;
    }

    @Transactional
    public OrderItemResponse create(OrderItemRequest request) {
        if (request == null || request.getProductId() == null || request.getOrderId() == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "productId e orderId são obrigatórios");
        }
        ProductEntity product = productRepository.findByIdAndDeletedAtIsNull(request.getProductId())
                .orElseThrow(() -> new RuntimeException("Product not found"));
        OrderEntity order = orderRepository.findByIdForUpdate(request.getOrderId())
                .orElseThrow(() -> new RuntimeException("Order not found"));
        lockAndValidateOrder(order);
        validateQuantity(order, request.getProductId(), request.getQuantity(), null);
        validateExtras(product, request.getExtras());

        OrderItemEntity entity = new OrderItemEntity(
                product, order, request.getQuantity(), request.getObservation(), product.getPrice());
        entity = repository.save(entity);
        saveExtras(entity, request.getExtras());
        tabService.recalculateTotalValue(order.getTab().getId());

        return toResponse(entity);
    }

    @Transactional
    public OrderItemResponse update(Long id, OrderItemRequest request) {
        if (request == null || request.getProductId() == null || request.getOrderId() == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "productId e orderId são obrigatórios");
        }
        OrderItemEntity entity = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("OrderItem not found"));
        if (!entity.getOrder().getId().equals(request.getOrderId())) {
            throw new ConflictException("Não é permitido mover um item entre pedidos");
        }

        ProductEntity product = productRepository.findByIdAndDeletedAtIsNull(request.getProductId())
                .orElseThrow(() -> new RuntimeException("Product not found"));
        OrderEntity order = orderRepository.findByIdForUpdate(request.getOrderId())
                .orElseThrow(() -> new RuntimeException("Order not found"));
        lockAndValidateOrder(order);
        validateQuantity(order, request.getProductId(), request.getQuantity(), id);
        validateExtras(product, request.getExtras());

        entity.setProduct(product);
        entity.setOrder(order);
        entity.setQuantity(request.getQuantity());
        entity.setObservation(request.getObservation());
        entity.setUnitPriceSnapshot(product.getPrice());
        entity = repository.save(entity);
        if (request.getExtras() != null) {
            itemExtraRepository.deleteAll(itemExtraRepository.findByOrderItemId(id));
            saveExtras(entity, request.getExtras());
        }
        tabService.recalculateTotalValue(order.getTab().getId());

        return toResponse(entity);
    }

    public List<OrderItemResponse> getAll() {
        return repository.findAll()
                .stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    public List<OrderItemResponse> getByOrderId(Long orderId) {
        return repository.findByOrderId(orderId)
                .stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    public OrderItemResponse getById(Long id) {
        OrderItemEntity entity = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("OrderItem not found"));
        return toResponse(entity);
    }

    @Transactional
    public void delete(Long id) {
        OrderItemEntity item = repository.findById(id).orElseThrow(() -> new RuntimeException("OrderItem not found"));
        OrderEntity order = orderRepository.findByIdForUpdate(item.getOrder().getId())
                .orElseThrow(() -> new RuntimeException("Order not found"));
        lockAndValidateOrder(order);
        itemExtraRepository.deleteAll(itemExtraRepository.findByOrderItemId(id));
        repository.delete(item);
        tabService.recalculateTotalValue(order.getTab().getId());
    }

    private void lockAndValidateOrder(OrderEntity order) {
        tabRepository.findByIdForUpdate(order.getTab().getId())
                .orElseThrow(() -> new RuntimeException("Tab not found"));
        if (order.getStatus() != OrderStatus.RECEIVED || Boolean.TRUE.equals(order.getTab().getClosed())) {
            throw new ConflictException("Somente pedidos recebidos em comandas abertas podem ser alterados");
        }
    }

    private void validateQuantity(OrderEntity order, Long productId, Short quantity, Long excludedItemId) {
        if (productId == null || quantity == null || quantity < 1 || quantity > 30) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "A quantidade do produto deve estar entre 1 e 30");
        }
        int total = repository.findByOrderId(order.getId()).stream()
                .filter(existing -> !existing.getId().equals(excludedItemId))
                .filter(existing -> existing.getProduct() != null && productId.equals(existing.getProduct().getId()))
                .mapToInt(existing -> existing.getQuantity().intValue())
                .sum() + quantity;
        if (total > 30) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "O produto " + productId + " excede o limite de 30 unidades por pedido");
        }
    }

    private void validateExtras(ProductEntity product, List<ItemExtraRequest> extras) {
        if (extras == null) return;
        java.util.Set<Long> ids = new java.util.HashSet<>();
        java.util.Set<Long> allowed = productExtraRepository.findActiveByProductId(product.getId()).stream()
                .map(pe -> pe.getExtra().getId()).collect(Collectors.toSet());
        for (ItemExtraRequest extra : extras) {
            if (extra == null || extra.getExtraId() == null || extra.getQuantity() == null
                    || extra.getQuantity() < 1 || extra.getQuantity() > 3 || !ids.add(extra.getExtraId())
                    || !allowed.contains(extra.getExtraId())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Cada adicional deve estar vinculado ao produto e ter quantity entre 1 e 3");
            }
        }
    }

    private void saveExtras(OrderItemEntity item, List<ItemExtraRequest> extras) {
        if (extras == null) return;
        for (ItemExtraRequest request : extras) {
            ExtraEntity extra = extraRepository.findByIdAndDeletedAtIsNull(request.getExtraId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Adicional não encontrado"));
            itemExtraRepository.save(new ItemExtraEntity(item, extra, request.getQuantity()));
        }
    }

    private OrderItemResponse toResponse(OrderItemEntity entity) {
        Long productId = entity.getProduct() != null ? entity.getProduct().getId() : null;
        String productName = entity.getProduct() != null ? entity.getProduct().getName() : null;
        String productImage = entity.getProduct() != null ? entity.getProduct().getImage() : null;
        Long orderId = entity.getOrder() != null ? entity.getOrder().getId() : null;

        List<ExtraResponse> extras = itemExtraRepository.findByOrderItemId(entity.getId())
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

        return new OrderItemResponse(
                entity.getId(), productId, productName, productImage, orderId,
                entity.getQuantity(), entity.getObservation(),
                entity.getUnitPriceSnapshot(), entity.getStatus(), extras, entity.getCreatedAt());
    }
}
