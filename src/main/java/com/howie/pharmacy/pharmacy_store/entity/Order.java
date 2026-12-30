package com.howie.pharmacy.pharmacy_store.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EntityListeners(AuditingEntityListener.class)
@Table(name = "orders")
public class Order {

    public enum Payment {
        CASH, CARD
    }

    public enum Status {
        PENDING_CONFIRM, CONFIRMED, PACKING, DELIVERY, DELIVERED, COMPLETE, CANCEL
    }

    public enum CancelledBy {
        CUSTOMER, ADMIN, SYSTEM
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Payment paymentMethod;

    @Column(nullable = false)
    private Boolean isPaid = false;

    @Column(precision = 10, scale = 2)
    private BigDecimal totalPrice;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING_CONFIRM;

    @Column(name = "cancel_reason", length = 50)
    private String cancelReason;

    @Column(name = "cancel_note", length = 500)
    private String cancelNote;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancelled_by", length = 20)
    private CancelledBy cancelledBy;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    // Mốc đổi trạng thái gần nhất, dùng để tính thời hạn tự hủy (updatedAt đổi theo
    // cả thanh toán)
    @Column(name = "status_changed_at")
    private LocalDateTime statusChangedAt = LocalDateTime.now();

    @Column()
    private String slugStatus;

    @Column()
    private String orderCode;

    // Mã số gửi sang PayOS (PayOS yêu cầu orderCode dạng số, không trùng lặp)
    @Column(name = "payos_order_code", unique = true)
    private Long payosOrderCode;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id")
    private Store store;

    @Column(name = "shipping_fee", nullable = false, precision = 10, scale = 2)
    private BigDecimal shippingFee = BigDecimal.ZERO;

    @Column(name = "distance_km", precision = 8, scale = 2)
    private BigDecimal distanceKm;

    @CreatedDate
    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @LastModifiedDate
    @Column(nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
    private List<OrderItem> orderItems;

    @OneToOne(mappedBy = "order", cascade = CascadeType.ALL)
    private ShippingAddress shippingAddress;

    public void addOrderItem(OrderItem item) {
        if (orderItems == null) {
            orderItems = new ArrayList<>();
        }
        orderItems.add(item);
        item.setOrder(this);
    }
}
