package com.pedidos.api_pedidos.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.data.domain.AuditorAware;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pedidos.api_pedidos.domain.entity.OrderEntity;
import com.pedidos.api_pedidos.domain.entity.TabEntity;
import com.pedidos.api_pedidos.domain.entity.TableEntity;
import com.pedidos.api_pedidos.domain.enums.TabStatus;
import com.pedidos.api_pedidos.domain.enums.OrderStatus;
import com.pedidos.api_pedidos.dto.tab.StartTabRequest;
import com.pedidos.api_pedidos.dto.tab.TabRequest;
import com.pedidos.api_pedidos.dto.tab.TabResponse;
import com.pedidos.api_pedidos.exception.ConflictException;
import com.pedidos.api_pedidos.exception.ResourceNotFoundException;
import com.pedidos.api_pedidos.repository.ItemExtraRepository;
import com.pedidos.api_pedidos.repository.OrderItemRepository;
import com.pedidos.api_pedidos.repository.OrderRepository;
import com.pedidos.api_pedidos.repository.TabRepository;
import com.pedidos.api_pedidos.repository.TableRepository;
import com.pedidos.api_pedidos.repository.UserRepository;

@Service
public class TabService {

    private final TabRepository repository;
    private final TableRepository tableRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ItemExtraRepository itemExtraRepository;
    private final UserRepository userRepository;
    private final AuditorAware<Long> auditorAware;
    private final TabFinancialCalculator financialCalculator = new TabFinancialCalculator();

    public TabService(TabRepository repository, TableRepository tableRepository,
                      OrderRepository orderRepository, OrderItemRepository orderItemRepository,
                      ItemExtraRepository itemExtraRepository, UserRepository userRepository,
                      AuditorAware<Long> auditorAware) {
        this.repository = repository;
        this.tableRepository = tableRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.itemExtraRepository = itemExtraRepository;
        this.userRepository = userRepository;
        this.auditorAware = auditorAware;
    }

    // ── Endpoints solicitados ─────────────────────────────────────────────────

    /**
     * Cria uma nova comanda a partir do código da mesa.
     * Lança exceção se já existir uma comanda aberta para a mesma mesa.
     */
    public TabResponse startTab(StartTabRequest request) {
        TableEntity table = tableRepository.findByCodeAndDeletedAtIsNull(request.getTableCode())
                .orElseThrow(() -> new ResourceNotFoundException("Mesa não encontrada: " + request.getTableCode()));

        repository.findByTableIdAndClosedFalse(table.getId()).ifPresent(existing -> {
            throw new ConflictException("A mesa " + request.getTableCode() + " já possui uma comanda aberta (id=" + existing.getId() + ")");
        });

        TabEntity entity = new TabEntity(BigDecimal.ZERO, table);
        entity = repository.save(entity);

        return toResponse(entity);
    }

    /**
     * Encerra a comanda. Após fechada, não pode receber mais pedidos.
     */
    @Transactional
    public TabResponse closeTab(Long id) {
        TabEntity entity = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Comanda não encontrada: " + id));

        if (Boolean.TRUE.equals(entity.getClosed())) {
            throw new ConflictException("A comanda já está fechada");
        }

        long pendingOrders = orderRepository.countByTabIdAndDeliveredFalse(id);
        if (pendingOrders > 0) {
            throw new ConflictException("A comanda possui " + pendingOrders + " pedido(s) não entregue(s)");
        }

        entity.setClosed(true);
        entity.setStatus(TabStatus.CLOSED);
        entity.setClosedAt(Instant.now());
        auditorAware.getCurrentAuditor()
                .flatMap(userRepository::findByIdAndDeletedAtIsNull)
                .ifPresent(entity::setClosedBy);
        entity = repository.save(entity);

        return toResponse(entity);
    }

    // ── CRUD padrão ───────────────────────────────────────────────────────────

    @Transactional
    public TabResponse create(TabRequest request) {
        TableEntity table = tableRepository.findByIdAndDeletedAtIsNull(request.getTableId())
                .orElseThrow(() -> new ResourceNotFoundException("Mesa não encontrada: " + request.getTableId()));

        TabEntity entity = new TabEntity(BigDecimal.ZERO, table);
        entity = repository.save(entity);
        recalculateTotalValue(entity.getId());
        entity = repository.findById(entity.getId()).orElse(entity);

        return toResponse(entity);
    }

    @Transactional
    public TabResponse update(Long id, TabRequest request) {
        TabEntity entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Comanda não encontrada: " + id));

        TableEntity table = tableRepository.findByIdAndDeletedAtIsNull(request.getTableId())
                .orElseThrow(() -> new ResourceNotFoundException("Mesa não encontrada: " + request.getTableId()));

        entity.setTable(table);
        entity = repository.save(entity);
        recalculateTotalValue(id);
        entity = repository.findById(id).orElse(entity);

        return toResponse(entity);
    }

    public List<TabResponse> getAll() {
        return repository.findAll()
                .stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    public TabResponse getById(Long id) {
        TabEntity entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Comanda não encontrada: " + id));
        return toResponse(entity);
    }

    public void delete(Long id) {
        repository.deleteById(id);
    }

    /**
     * Recalcula o valor total da comanda baseado em todos os itens e seus extras.
     */
    @Transactional
    public void recalculateTotalValue(Long tabId) {
        TabEntity tab = repository.findById(tabId)
                .orElseThrow(() -> new ResourceNotFoundException("Comanda não encontrada: " + tabId));

        List<OrderEntity> orders = orderRepository.findByTabId(tabId);
        BigDecimal subtotal = BigDecimal.ZERO;

        for (OrderEntity order : orders) {
            if (order.getStatus() == OrderStatus.CANCELLED) continue;
            List<com.pedidos.api_pedidos.domain.entity.OrderItemEntity> items = orderItemRepository.findByOrderId(order.getId());
            
            for (com.pedidos.api_pedidos.domain.entity.OrderItemEntity item : items) {
                // Adiciona (quantidade * preço unitário do snapshot)
                BigDecimal itemTotal = item.getUnitPriceSnapshot().multiply(BigDecimal.valueOf(item.getQuantity()));
                subtotal = subtotal.add(itemTotal);

                // Adiciona os extras
                List<com.pedidos.api_pedidos.domain.entity.ItemExtraEntity> extras = 
                    itemExtraRepository.findByOrderItemId(item.getId());
                for (com.pedidos.api_pedidos.domain.entity.ItemExtraEntity extra : extras) {
                    BigDecimal extraPrice = extra.getUnitPriceSnapshot() != null
                            ? extra.getUnitPriceSnapshot() : extra.getExtra().getPrice();
                    subtotal = subtotal.add(extraPrice.multiply(BigDecimal.valueOf(extra.getQuantity()))
                            .multiply(BigDecimal.valueOf(item.getQuantity())));
                }
            }
        }

        TabFinancialCalculator.Breakdown breakdown = financialCalculator.calculate(subtotal);
        tab.setSubtotal(breakdown.subtotal());
        tab.setServiceFeeRate(breakdown.serviceFeeRate());
        tab.setServiceFeeAmount(breakdown.serviceFeeAmount());
        tab.setDiscountBase(breakdown.discountBase());
        tab.setDiscountRate(breakdown.discountRate());
        tab.setDiscountAmount(breakdown.discountAmount());
        tab.setTotalValue(breakdown.totalValue());
        repository.save(tab);
    }

    // ── Helper ────────────────────────────────────────────────────────────────

    private TabResponse toResponse(TabEntity entity) {
        Long tableId = entity.getTable() != null ? entity.getTable().getId() : null;
        String tableCode = entity.getTable() != null ? entity.getTable().getCode() : null;
        TabResponse response = new TabResponse(entity.getId(), entity.getTotalValue(), entity.getClosed(), tableId, tableCode,
                entity.getOpenedAt(), entity.getCreatedAt(), entity.getSubtotal(), entity.getServiceFeeRate(),
                entity.getServiceFeeAmount(), entity.getDiscountBase(), entity.getDiscountRate(), entity.getDiscountAmount());
        response.setTableNumber(entity.getTable() != null ? entity.getTable().getNumber() : null);
        return response;
    }
}
