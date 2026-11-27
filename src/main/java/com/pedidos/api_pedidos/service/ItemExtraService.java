package com.pedidos.api_pedidos.service;

import org.springframework.stereotype.Service;

import com.pedidos.api_pedidos.domain.entity.ExtraEntity;
import com.pedidos.api_pedidos.domain.entity.ItemExtraEntity;
import com.pedidos.api_pedidos.domain.entity.OrderItemEntity;
import com.pedidos.api_pedidos.dto.item_extra.ItemExtraRequest;
import com.pedidos.api_pedidos.dto.item_extra.ItemExtraResponse;
import com.pedidos.api_pedidos.repository.ExtraRepository;
import com.pedidos.api_pedidos.repository.ItemExtraRepository;
import com.pedidos.api_pedidos.repository.OrderItemRepository;
import com.pedidos.api_pedidos.repository.ProductExtraRepository;
import com.pedidos.api_pedidos.repository.OrderRepository;
import com.pedidos.api_pedidos.repository.TabRepository;
import com.pedidos.api_pedidos.domain.enums.OrderStatus;
import com.pedidos.api_pedidos.exception.ConflictException;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class ItemExtraService {

    private final ItemExtraRepository repository;
    private final OrderItemRepository orderItemRepository;
    private final ExtraRepository extraRepository;
    private final ProductExtraRepository productExtraRepository;
    private final OrderRepository orderRepository;
    private final TabRepository tabRepository;
    private final TabService tabService;

    public ItemExtraService(ItemExtraRepository repository,
                            OrderItemRepository orderItemRepository,
                            ExtraRepository extraRepository,
                            ProductExtraRepository productExtraRepository,
                            OrderRepository orderRepository,
                            TabRepository tabRepository,
                            TabService tabService) {
        this.repository = repository;
        this.orderItemRepository = orderItemRepository;
        this.extraRepository = extraRepository;
        this.productExtraRepository = productExtraRepository;
        this.orderRepository = orderRepository;
        this.tabRepository = tabRepository;
        this.tabService = tabService;
    }

    @Transactional
    public ItemExtraResponse create(ItemExtraRequest request) {
        if (request == null || request.getOrderItemId() == null || request.getExtraId() == null
                || request.getQuantity() == null || request.getQuantity() < 1 || request.getQuantity() > 3) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
                    "Informe orderItemId, extraId e quantity entre 1 e 3");
        }
        OrderItemEntity orderItem = orderItemRepository.findById(request.getOrderItemId())
                .orElseThrow(() -> new RuntimeException("OrderItem not found"));
        var order = orderRepository.findByIdForUpdate(orderItem.getOrder().getId())
                .orElseThrow(() -> new RuntimeException("Order not found"));
        var tab = tabRepository.findByIdForUpdate(order.getTab().getId())
                .orElseThrow(() -> new RuntimeException("Tab not found"));
        if (order.getStatus() != OrderStatus.RECEIVED || Boolean.TRUE.equals(tab.getClosed())) {
            throw new ConflictException("Somente pedidos recebidos em comandas abertas podem ser alterados");
        }
        if (repository.findByOrderItemId(orderItem.getId()).stream()
                .anyMatch(existing -> existing.getExtra().getId().equals(request.getExtraId()))) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT, "Este adicional já existe no item");
        }
        ExtraEntity extra = extraRepository.findByIdAndDeletedAtIsNull(request.getExtraId())
                .orElseThrow(() -> new RuntimeException("Extra not found"));
        boolean allowedForProduct = productExtraRepository.findActiveByProductId(orderItem.getProduct().getId()).stream()
                .anyMatch(productExtra -> productExtra.getExtra().getId().equals(extra.getId()));
        if (!allowedForProduct) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "Adicional não vinculado ao produto");
        }

        ItemExtraEntity entity = new ItemExtraEntity(orderItem, extra, request.getQuantity());
        entity = repository.save(entity);
        tabService.recalculateTotalValue(tab.getId());

        return toResponse(entity);
    }

    public List<ItemExtraResponse> getAll() {
        return repository.findAll()
                .stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    public List<ItemExtraResponse> getByOrderItemId(Long orderItemId) {
        return repository.findByOrderItemId(orderItemId)
                .stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    public ItemExtraResponse getById(Long id) {
        ItemExtraEntity entity = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("ItemExtra not found"));
        return toResponse(entity);
    }

    @Transactional
    public void delete(Long id) {
        ItemExtraEntity entity = repository.findById(id).orElseThrow(() -> new RuntimeException("ItemExtra not found"));
        var order = orderRepository.findByIdForUpdate(entity.getOrderItem().getOrder().getId())
                .orElseThrow(() -> new RuntimeException("Order not found"));
        var tab = tabRepository.findByIdForUpdate(order.getTab().getId())
                .orElseThrow(() -> new RuntimeException("Tab not found"));
        if (order.getStatus() != OrderStatus.RECEIVED || Boolean.TRUE.equals(tab.getClosed())) {
            throw new ConflictException("Somente pedidos recebidos em comandas abertas podem ser alterados");
        }
        repository.delete(entity);
        tabService.recalculateTotalValue(tab.getId());
    }

    private ItemExtraResponse toResponse(ItemExtraEntity entity) {
        Long orderItemId = entity.getOrderItem() != null ? entity.getOrderItem().getId() : null;
        Long extraId = entity.getExtra() != null ? entity.getExtra().getId() : null;
        return new ItemExtraResponse(entity.getId(), orderItemId, extraId, entity.getQuantity(), entity.getCreatedAt());
    }
}
