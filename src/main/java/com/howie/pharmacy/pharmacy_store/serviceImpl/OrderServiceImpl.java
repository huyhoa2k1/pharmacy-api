package com.howie.pharmacy.pharmacy_store.serviceImpl;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import com.howie.pharmacy.pharmacy_store.config.RabbitMQConfig;
import com.howie.pharmacy.pharmacy_store.dto.common.PagerRequest;
import com.howie.pharmacy.pharmacy_store.dto.common.PagerRequest.FilterOp;
import com.howie.pharmacy.pharmacy_store.dto.order.OrderSearchRequest;
import com.howie.pharmacy.pharmacy_store.dto.order.OrderCreateDto;
import com.howie.pharmacy.pharmacy_store.dto.order.OrderDto;
import com.howie.pharmacy.pharmacy_store.dto.order.OrderResponseDto;
import com.howie.pharmacy.pharmacy_store.dto.shippingaddress.ShippingAddressCreateDto;
import com.howie.pharmacy.pharmacy_store.entity.Order;
import com.howie.pharmacy.pharmacy_store.entity.OrderItem;
import com.howie.pharmacy.pharmacy_store.entity.Product;
import com.howie.pharmacy.pharmacy_store.entity.Order.Status;
import com.howie.pharmacy.pharmacy_store.entity.ShippingAddress;
import com.howie.pharmacy.pharmacy_store.entity.Store;
import com.howie.pharmacy.pharmacy_store.entity.StoreInventory;
import com.howie.pharmacy.pharmacy_store.entity.User;
import com.howie.pharmacy.pharmacy_store.exception.AppExceptions.BadRequestException;
import com.howie.pharmacy.pharmacy_store.mapper.OrderItemMapper;
import com.howie.pharmacy.pharmacy_store.mapper.OrderMapper;
import com.howie.pharmacy.pharmacy_store.mapper.ShippingAddressMapper;
import com.howie.pharmacy.pharmacy_store.rabbitmq.event.OrderCreateEvent;
import com.howie.pharmacy.pharmacy_store.repository.OrderRepository;
import com.howie.pharmacy.pharmacy_store.repository.ProductRepository;
import com.howie.pharmacy.pharmacy_store.repository.StoreInventoryRepository;
import com.howie.pharmacy.pharmacy_store.repository.UserRepository;
import com.howie.pharmacy.pharmacy_store.services.OrderService;
import com.howie.pharmacy.pharmacy_store.services.ShippingQuoteService;
import com.howie.pharmacy.pharmacy_store.utils.SpecificationBuilder;
import com.howie.pharmacy.pharmacy_store.utils.SpecificationBuilder.Field;

import jakarta.transaction.Transactional;

@Service
public class OrderServiceImpl implements OrderService {

    private static final Logger LOGGER = LoggerFactory.getLogger(OrderServiceImpl.class);
    private static final String REASON_OTHER = "OTHER";
    private static final Set<String> CANCEL_REASONS = Set.of(
            // khách
            "CHANGED_MIND", "ORDERED_BY_MISTAKE", "FOUND_BETTER_PRICE", "WRONG_ADDRESS",
            // cửa hàng
            "OUT_OF_STOCK", "CUSTOMER_UNREACHABLE", "INVALID_PRESCRIPTION",
            // hệ thống
            "PAYMENT_EXPIRED", "STORE_NOT_CONFIRMED", "NOT_FULFILLED_IN_TIME",
            REASON_OTHER);

    private final OrderRepository orderRepository;
    private final OrderMapper orderMapper;
    private final ShippingAddressMapper shippingAddressMapper;
    private final RabbitTemplate rabbitTemplate;
    private final OrderItemMapper orderItemMapper;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final com.howie.pharmacy.pharmacy_store.services.NotificationService notificationService;
    private final StoreInventoryRepository storeInventoryRepository;
    private final ShippingQuoteService shippingQuoteService;

    public OrderServiceImpl(OrderRepository orderRepository, OrderMapper orderMapper,
            ShippingAddressMapper shippingAddressMapper, RabbitTemplate rabbitTemplate, OrderItemMapper orderItemMapper,
            ProductRepository productRepository, UserRepository userRepository,
            com.howie.pharmacy.pharmacy_store.services.NotificationService notificationService,
            StoreInventoryRepository storeInventoryRepository, ShippingQuoteService shippingQuoteService) {
        this.orderRepository = orderRepository;
        this.orderMapper = orderMapper;
        this.shippingAddressMapper = shippingAddressMapper;
        this.rabbitTemplate = rabbitTemplate;
        this.orderItemMapper = orderItemMapper;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.storeInventoryRepository = storeInventoryRepository;
        this.shippingQuoteService = shippingQuoteService;
    }

    @Override
    public List<OrderResponseDto> getAllOrders() {
        List<Order> orders = orderRepository.findAll();
        return orderMapper.toResponseDtoList(orders);
    }

    private static final Map<String, Field> ORDER_FIELDS = Map.ofEntries(
            Map.entry("id", Field.of("id")),
            Map.entry("orderCode", Field.of("orderCode")),
            Map.entry("status", Field.of("status")),
            Map.entry("paymentMethod", Field.of("paymentMethod")),
            Map.entry("isPaid", Field.of("isPaid")),
            Map.entry("totalPrice", Field.of("totalPrice", FilterOp.BETWEEN)),
            Map.entry("createdAt", Field.of("createdAt", FilterOp.BETWEEN)),
            Map.entry("userId", Field.of("user.id")),
            Map.entry("storeId", Field.of("store.id")));

    @Override
    public Page<OrderResponseDto> getAllOrders(OrderSearchRequest request) {
        PagerRequest pager = request.getPager() != null ? request.getPager() : new PagerRequest();

        Specification<Order> spec = SpecificationBuilder.<Order>build(pager, ORDER_FIELDS);
        if (request.getUserId() != null) {
            Integer userId = request.getUserId();
            spec = spec.and((root, q, cb) -> cb.equal(root.get("user").get("id"), userId));
        }

        Pageable pageable = SpecificationBuilder.pageable(pager, ORDER_FIELDS, Sort.by(Sort.Direction.DESC, "id"));
        return orderRepository.findAll(spec, pageable).map(orderMapper::toResponseDto);
    }

    @Override
    public OrderDto getOrderById(Integer id) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Order not found"));
        return orderMapper.toDto(order);
    }

    @Override
    @Transactional
    public OrderDto createOrder(OrderCreateDto orderCreateDto) {

        String currentUserPhone = SecurityContextHolder.getContext().getAuthentication().getName();
        User currentUser = userRepository.findByPhone(currentUserPhone).orElse(null);

        User existingUser = userRepository.findByPhone(orderCreateDto.getShippingAddress().getPhone()).orElse(null);

        Order order = orderMapper.toEntity(orderCreateDto);

        if (existingUser != null) {
            order.setUser(existingUser);
        } else if (currentUser != null) {
            order.setUser(currentUser);
        } else {
            throw new IllegalArgumentException("No user found for the provided phone number.");
        }

        if (orderCreateDto.getShippingAddress() != null) {
            ShippingAddress shippingAddress = shippingAddressMapper.toEntity(orderCreateDto.getShippingAddress());
            shippingAddress.setOrder(order);
            order.setShippingAddress(shippingAddress);
        } else {
            throw new IllegalArgumentException("Shipping address is required to create an order.");
        }

        // Cửa hàng, khoảng cách và phí ship luôn do server tính; toạ độ chỉ là vị trí
        // khách chọn
        ShippingAddressCreateDto addressDto = orderCreateDto.getShippingAddress();
        ShippingQuoteService.Quote quote = shippingQuoteService.calculateForAddress(addressDto.getLatitude(),
                addressDto.getLongitude(), addressDto.getProvince(), addressDto.getWard(), addressDto.getAddress(),
                orderCreateDto.getOrderItems());
        order.getShippingAddress().setLatitude(quote.latitude());
        order.getShippingAddress().setLongitude(quote.longitude());

        BigDecimal calculatedTotal = BigDecimal.ZERO;
        if (orderCreateDto.getOrderItems() != null && !orderCreateDto.getOrderItems().isEmpty()) {
            for (var itemDto : orderCreateDto.getOrderItems()) {
                OrderItem item = orderItemMapper.toEntity(itemDto);
                Product product = productRepository.findById(itemDto.getProductId())
                        .orElseThrow(() -> new IllegalArgumentException("Product not found"));
                if (product.getAmount() < item.getAmount()) {
                    throw new IllegalArgumentException("Not enough stock for product: " + product.getName());
                }
                product.setAmount(product.getAmount() - item.getAmount());
                productRepository.save(product);

                StoreInventory inventory = storeInventoryRepository
                        .findForUpdate(quote.store().getId(), product.getId())
                        .orElseThrow(() -> new BadRequestException(
                                "Not enough stock at the selected store for product: " + product.getName()));
                if (inventory.getAmount() < item.getAmount()) {
                    throw new BadRequestException(
                            "Not enough stock at the selected store for product: " + product.getName());
                }
                inventory.setAmount(inventory.getAmount() - item.getAmount());
                storeInventoryRepository.save(inventory);
                item.setProduct(product);
                item.setOrder(order);
                BigDecimal itemTotal = product.getPrice().multiply(BigDecimal.valueOf(item.getAmount()));
                calculatedTotal = calculatedTotal.add(itemTotal);

                order.addOrderItem(item);
            }
        } else {
            throw new IllegalArgumentException("At least one order item is required to create an order.");
        }
        order.setStore(quote.store());
        order.setDistanceKm(quote.distanceKm());
        order.setShippingFee(quote.shippingFee());
        // Khách được miễn phí ship nên totalPrice chỉ gồm tiền hàng (cả số gửi sang
        // PayOS)
        order.setTotalPrice(calculatedTotal);
        if (order.getOrderCode() == null || order.getOrderCode().isEmpty()) {
            order.setOrderCode(UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        }
        order.setSlugStatus(order.getStatus().name().toLowerCase());
        Order savedOrder = orderRepository.save(order);

        OrderCreateEvent orderCreateEvent = new OrderCreateEvent();
        orderCreateEvent.setOrderId(savedOrder.getId());
        orderCreateEvent.setUserId(1);

        // Gửi sự kiện OrderCreateEvent đến RabbitMQ
        rabbitTemplate.convertAndSend(RabbitMQConfig.ORDER_EVENTS_EXCHANGE, RabbitMQConfig.ORDER_CREATED_ROUTING_KEY,
                orderCreateEvent);
        System.out.println("Order " + savedOrder.getId() + " created and event published to RabbitMQ.");

        try {
            java.util.Map<String, Object> notifyData = java.util.Map.of(
                    "orderId", savedOrder.getId(),
                    "orderCode", savedOrder.getOrderCode());
            notificationService.createNotification("New order created", notifyData);
        } catch (Exception ex) {
            System.err.println("Failed to create/send notification: " + ex.getMessage());
        }

        return orderMapper.toDto(savedOrder);
    }

    @Override
    public OrderDto updateOrder(Integer id, OrderCreateDto orderCreateDto) {
        // TODO Auto-generated method stub
        throw new UnsupportedOperationException("Unimplemented method 'updateOrder'");
    }

    @Override
    public void deleteOrder(Integer id) {
        // TODO Auto-generated method stub
        throw new UnsupportedOperationException("Unimplemented method 'deleteOrder'");
    }

    private void restockProducts(Order order) {
        Store store = order.getStore();
        for (OrderItem item : order.getOrderItems()) {
            Product product = item.getProduct();
            if (product != null) {
                int updatedAmount = product.getAmount() + item.getAmount();
                product.setAmount(updatedAmount);
                productRepository.save(product);

                // Đơn cũ (trước khi có cửa hàng) không có store nên chỉ hoàn kho chung
                if (store != null) {
                    StoreInventory inventory = storeInventoryRepository
                            .findForUpdate(store.getId(), product.getId())
                            .orElseGet(() -> {
                                StoreInventory created = new StoreInventory();
                                created.setStore(store);
                                created.setProduct(product);
                                return created;
                            });
                    inventory.setAmount(inventory.getAmount() + item.getAmount());
                    storeInventoryRepository.save(inventory);
                }
            }
        }
    }

    private static final Map<Status, Set<Status>> TRANSITIONS = Map.of(
            Status.PENDING_CONFIRM, EnumSet.of(Status.CONFIRMED, Status.CANCEL),
            Status.CONFIRMED, EnumSet.of(Status.PACKING, Status.CANCEL),
            Status.PACKING, EnumSet.of(Status.DELIVERY, Status.CANCEL),
            Status.DELIVERY, EnumSet.of(Status.DELIVERED),
            Status.DELIVERED, EnumSet.of(Status.COMPLETE),
            Status.COMPLETE, EnumSet.noneOf(Status.class),
            Status.CANCEL, EnumSet.noneOf(Status.class));

    // Khách chỉ được hủy khi cửa hàng chưa bắt đầu soạn hàng
    private static final Set<Status> CUSTOMER_CANCELLABLE = EnumSet.of(Status.PENDING_CONFIRM, Status.CONFIRMED);

    @Override
    @Transactional
    public OrderDto updateOrderStatus(Integer id, Status newStatus, CancelInfo cancelInfo) {
        Order order = orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new IllegalArgumentException("Order not found"));
        Status current = order.getStatus();
        if (!TRANSITIONS.get(current).contains(newStatus)) {
            throw new BadRequestException("Cannot change order status from " + current + " to " + newStatus);
        }

        LocalDateTime now = LocalDateTime.now();
        if (newStatus == Status.CANCEL) {
            if (cancelInfo == null || cancelInfo.reason() == null || !CANCEL_REASONS.contains(cancelInfo.reason())) {
                throw new BadRequestException("A valid cancel reason is required");
            }
            if (cancelInfo.cancelledBy() == Order.CancelledBy.CUSTOMER) {
                assertOwnedByCaller(order);
                if (!CUSTOMER_CANCELLABLE.contains(current)) {
                    throw new BadRequestException("Order can no longer be cancelled by the customer");
                }
            }
            if (cancelInfo.reason().equals(REASON_OTHER)
                    && (cancelInfo.note() == null || cancelInfo.note().isBlank())) {
                throw new BadRequestException("A note is required when the cancel reason is OTHER");
            }
            restockProducts(order);
            if (Boolean.TRUE.equals(order.getIsPaid())) {
                LOGGER.warn("Order {} was cancelled after payment; manual refund required", order.getId());
            }
            order.setCancelReason(cancelInfo.reason());
            String note = cancelInfo.note() == null ? null : cancelInfo.note().trim();
            order.setCancelNote(note != null && note.length() > 500 ? note.substring(0, 500) : note);
            order.setCancelledBy(cancelInfo.cancelledBy());
            order.setCancelledAt(now);
        }
        order.setStatus(newStatus);
        order.setStatusChangedAt(now);
        order.setSlugStatus(newStatus.name().toLowerCase());
        Order savedOrder = orderRepository.save(order);
        return orderMapper.toDto(savedOrder);
    }

    private void assertOwnedByCaller(Order order) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        String phone = auth == null ? null : auth.getName();
        if (phone == null || order.getUser() == null || !phone.equals(order.getUser().getPhone())) {
            throw new BadRequestException("You can only cancel your own orders");
        }
    }

}
