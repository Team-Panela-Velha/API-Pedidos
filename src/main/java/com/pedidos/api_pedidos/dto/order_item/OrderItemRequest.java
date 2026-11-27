package com.pedidos.api_pedidos.dto.order_item;

import java.util.List;
import com.pedidos.api_pedidos.dto.item_extra.ItemExtraRequest;

public class OrderItemRequest {

    private Long productId;
    private Long orderId;
    private Short quantity;
    private String observation;
    private List<ItemExtraRequest> extras;

    public Long getProductId() { return productId; }
    public void setProductId(Long productId) { this.productId = productId; }

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }

    public Short getQuantity() { return quantity; }
    public void setQuantity(Short quantity) { this.quantity = quantity; }

    public String getObservation() { return observation; }
    public void setObservation(String observation) { this.observation = observation; }

    public List<ItemExtraRequest> getExtras() { return extras; }
    public void setExtras(List<ItemExtraRequest> extras) { this.extras = extras; }

    /** Explicitly reject the retired IDs-only contract instead of silently ignoring it. */
    public void setExtraIds(List<Long> extraIds) {
        if (extraIds != null) {
            throw new IllegalArgumentException("extraIds foi removido; envie extras com extraId e quantity");
        }
    }
}
