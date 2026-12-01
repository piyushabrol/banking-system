package com.banking.banking_system.repository;

import com.banking.banking_system.entity.FailedTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FailedTransactionRepository extends JpaRepository<FailedTransaction, Long> {

    List<FailedTransaction> findByTransactionId(String transactionId);

    List<FailedTransaction> findByErrorCategory(String errorCategory);

    List<FailedTransaction> findByAction(String action);
}
