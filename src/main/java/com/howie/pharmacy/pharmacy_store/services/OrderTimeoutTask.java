package com.howie.pharmacy.pharmacy_store.services;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.howie.pharmacy.pharmacy_store.entity.Order;
import com.howie.pharmacy.pharmacy_store.repository.OrderRepository;
import com.howie.pharmacy.pharmacy_store.services.OrderService.CancelInfo;

@Component
public class OrderTimeoutTask {
    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutTask.class);

    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final long pendingConfirmHours;
    private final long fulfillmentHours;
    private final long deliveryAlertHours;
    private final long autoCompleteHours;

    public OrderTimeoutTask(OrderRepository orderRepository, OrderService orderService,
            @Value("${pharmacy.order.pending-confirm-timeout-hours:24}") long pendingConfirmHours,
            @Value("${pharmacy.order.fulfillment-timeout-hours:48}") long fulfillmentHours,
            @Value("${pharmacy.order.delivery-alert-hours:168}") long deliveryAlertHours,
            @Value("${pharmacy.order.auto-complete-hours:72}") long autoCompleteHours) {
        this.orderRepository = orderRepository;
        this.orderService = orderService;
        this.pendingConfirmHours = pendingConfirmHours;
        this.fulfillmentHours = fulfillmentHours;
        this.deliveryAlertHours = deliveryAlertHours;
        this.autoCompleteHours = autoCompleteHours;
    }

    @Scheduled(fixedDelayString = "${pharmacy.order.timeout-check-delay:300000}")
    public void run() {
        LocalDateTime now = LocalDateTime.now();
        cancelAll(Set.of(Order.Status.PENDING_CONFIRM), now.minusHours(pendingConfirmHours), "STORE_NOT_CONFIRMED");
        cancelAll(Set.of(Order.Status.CONFIRMED, Order.Status.PACKING), now.minusHours(fulfillmentHours),
                "NOT_FULFILLED_IN_TIME");

        for (Integer id : ids(Set.of(Order.Status.DELIVERED), now.minusHours(autoCompleteHours))) {
            try {
                orderService.updateOrderStatus(id, Order.Status.COMPLETE, null);
            } catch (Exception e) {
                log.warn("Failed to auto-complete order {}: {}", id, e.getMessage());
            }
        }

        // Đơn đang giao quá lâu không tự hủy vì hàng có thể đã tới tay khách
        List<Integer> stuck = ids(Set.of(Order.Status.DELIVERY), now.minusHours(deliveryAlertHours));
        if (!stuck.isEmpty()) {
            log.warn("Orders in DELIVERY longer than {}h need manual review: {}", deliveryAlertHours, stuck);
        }
    }

    private void cancelAll(Set<Order.Status> statuses, LocalDateTime cutoff, String reason) {
        for (Integer id : ids(statuses, cutoff)) {
            try {
                orderService.updateOrderStatus(id, Order.Status.CANCEL,
                        new CancelInfo(reason, null, Order.CancelledBy.SYSTEM));
            } catch (Exception e) {
                log.warn("Failed to auto-cancel order {}: {}", id, e.getMessage());
            }
        }
    }

    private List<Integer> ids(Set<Order.Status> statuses, LocalDateTime cutoff) {
        return orderRepository.findIdsByStatusInAndStatusChangedAtBefore(statuses, cutoff);
    }
}
