package com.elearning.order.repository;

import com.elearning.order.entity.PaymentTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, UUID> {
    boolean existsByGatewayTxnId(String gatewayTxnId);
}
