package com.banking.banking_system.repository;

import com.banking.banking_system.entity.TransactionAudit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TransactionAuditRepository extends JpaRepository<TransactionAudit, Long> {

    List<TransactionAudit> findByTransactionId(String transactionId);

    List<TransactionAudit> findByStatus(String status);

    List<TransactionAudit> findByActionAndStatus(String action, String status);

    List<TransactionAudit> findAllByOrderByTimestampDesc();
}
