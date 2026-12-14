package com.edublitz.orderservice.service;

import com.edublitz.orderservice.model.Order;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Sends non-blocking lifecycle emails to the hospital user who placed the order.
 * Mail failures are logged and never roll back a committed order/payment.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderNotificationService {

    private final JavaMailSender mailSender;

    @Value("${MAIL_FROM:${MAIL_USERNAME:}}")
    private String fromAddress;

    @Async
    public void orderCreated(Order order) {
        send(order, "Order received: " + order.getOrderNumber(),
                "Your medicine order has been created and is awaiting distributor approval.");
    }

    @Async
    public void orderApproved(Order order) {
        send(order, "Order approved: " + order.getOrderNumber(),
                "Your medicine order has been approved. The distributor is preparing it for dispatch.");
    }

    @Async
    public void orderRejected(Order order) {
        send(order, "Order rejected: " + order.getOrderNumber(),
                "Your medicine order was rejected. Reason: "
                        + safe(order.getRejectionReason()));
    }

    @Async
    public void orderDispatched(Order order) {
        send(order, "Order dispatched: " + order.getOrderNumber(),
                "Your medicine order has been dispatched. Tracking number: "
                        + safe(order.getTrackingNumber())
                        + ". You can view live delivery tracking in MedFarma.");
    }

    @Async
    public void orderDelivered(Order order) {
        send(order, "Order delivered: " + order.getOrderNumber(),
                "Delivery has been confirmed for your medicine order.");
    }

    @Async
    public void paymentRecorded(Order order, BigDecimal amount) {
        send(order, "Payment recorded: " + order.getOrderNumber(),
                "A payment of " + amount + " has been recorded. Payment status: "
                        + safe(order.getInvoice() == null ? null
                        : order.getInvoice().getPaymentStatus())
                        + ". Balance due: "
                        + (order.getInvoice() == null ? "not available"
                        : order.getInvoice().getBalanceDue()) + ".");
    }

    private void send(Order order, String subject, String body) {
        Set<String> recipients = new LinkedHashSet<>();
        if (order.getCreatedByEmail() != null && !order.getCreatedByEmail().isBlank()) {
            recipients.add(order.getCreatedByEmail());
        }
        if (order.getDistributorContactEmail() != null && !order.getDistributorContactEmail().isBlank()) {
            recipients.add(order.getDistributorContactEmail());
        }
        if (recipients.isEmpty()) {
            log.info("Skipping order email for {}: no recipient email is available",
                    order.getOrderNumber());
            return;
        }

        for (String recipient : recipients) {
            try {
                SimpleMailMessage message = new SimpleMailMessage();
                if (fromAddress != null && !fromAddress.isBlank()) {
                    message.setFrom(fromAddress);
                }
                message.setTo(recipient);
                message.setSubject("[MedFarma] " + subject);
                message.setText(body + "\n\nOrder: " + order.getOrderNumber()
                        + "\nMedFarma Medical ERP");
                mailSender.send(message);
                log.info("Order notification sent for {} to {}",
                        order.getOrderNumber(), recipient);
            } catch (Exception ex) {
                log.warn("Could not send order notification for {} to {}: {}",
                        order.getOrderNumber(), recipient, ex.getMessage());
            }
        }
    }

    private String safe(String value) {
        return value == null || value.isBlank() ? "Not provided" : value;
    }
}
