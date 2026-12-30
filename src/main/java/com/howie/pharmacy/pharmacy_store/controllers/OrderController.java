package com.howie.pharmacy.pharmacy_store.controllers;

import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.howie.pharmacy.pharmacy_store.dto.order.OrderCreateDto;
import com.howie.pharmacy.pharmacy_store.dto.order.OrderDto;
import com.howie.pharmacy.pharmacy_store.dto.order.OrderResponseDto;
import com.howie.pharmacy.pharmacy_store.dto.order.OrderSearchRequest;
import com.howie.pharmacy.pharmacy_store.entity.Order;
import com.howie.pharmacy.pharmacy_store.services.OrderService;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping("/getAllOrders")
    public ResponseEntity<Page<OrderResponseDto>> getAllOrders(@RequestBody OrderSearchRequest request) {
        return new ResponseEntity<>(orderService.getAllOrders(request), HttpStatus.OK);
    }

    @PostMapping
    public ResponseEntity<OrderDto> createOrder(@RequestBody OrderCreateDto orderCreateDto) {
        OrderDto newOrder = orderService.createOrder(orderCreateDto);
        return new ResponseEntity<>(newOrder, HttpStatus.CREATED);
    }

    @PatchMapping("/status")
    public ResponseEntity<OrderDto> updateOrderStatus(@RequestBody Map<String, String> statusUpdate) {
        Integer id = Integer.valueOf(statusUpdate.get("orderId"));
        String status = statusUpdate.get("status");
        Order.Status newStatus = Order.Status.valueOf(status.toUpperCase());
        OrderService.CancelInfo cancelInfo = null;
        if (newStatus == Order.Status.CANCEL) {
            // SYSTEM chỉ dành cho tác vụ nội bộ, không nhận từ API
            Order.CancelledBy by = "CUSTOMER".equalsIgnoreCase(statusUpdate.get("cancelledBy"))
                    ? Order.CancelledBy.CUSTOMER
                    : Order.CancelledBy.ADMIN;
            cancelInfo = new OrderService.CancelInfo(statusUpdate.get("reason"), statusUpdate.get("note"), by);
        }
        OrderDto updatedOrder = orderService.updateOrderStatus(id, newStatus, cancelInfo);
        return new ResponseEntity<>(updatedOrder, HttpStatus.OK);
    }
}
