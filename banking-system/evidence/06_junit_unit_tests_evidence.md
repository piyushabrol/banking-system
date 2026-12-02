# Evidence 06 — JUnit 5 + Mockito Isolated Unit Tests

- **Auto-Generated Timestamp:** `2026-12-02 19:33:56.778`
- **Test Suite:** `com.banking.banking_system.unit.BankingServiceUnitTest`
- **Framework:** JUnit 5 (`Jupiter`) + Mockito (`@ExtendWith(MockitoExtension.class)`)
- **Total Unit Tests Executed:** `6` (`0` Failures, `0` Errors)

## Executed Unit Test Cases & Timings

| # | Unit Test Method | Verified Invariant / Business Rule | Result | Duration |
| :-: | :--- | :--- | :-: | :-: |
| 1 | `unitDepositValidatesAmountAndUpdatesActiveAccount` | Deposit validation (`<= 0`) + valid `₹500` credit | `PASS` | `20 ms` |
| 2 | `unitWithdrawRejectsInsufficientBalanceAndInactiveAccount` | `InsufficientBalanceException` & `INACTIVE` guard | `PASS` | `4 ms` |
| 3 | `unitMissingAccountThrowsAccountNotFoundException` | `AccountNotFoundException` on unknown account | `PASS` | `1 ms` |
| 4 | `unitTransferAcquiresLocksInDeterministicAscendingOrder` | `ACC9000 -> ACC1000` locks `ACC1000` then `ACC9000` | `PASS` | `1 ms` |
| 5 | `unitTransferIdempotencyShortCircuitsDuplicateTransactionId` | Duplicate `transactionId` returns cached tx, 0 DB writes | `PASS` | `4 ms` |
| 6 | `unitTransferRejectsSameAccountAndInvalidInputs` | Self-transfer & null payload rejected pre-lock | `PASS` | `2 ms` |

## Key Validations Proven in Isolation
1. **Validation Gate:** Null, zero, or negative amounts and self-transfers (`from == to`) throw `InvalidTransactionException` before touching account balances.
2. **Custom Domain Exceptions:** Missing accounts throw `AccountNotFoundException`; inactive accounts throw `InvalidTransactionException`; insufficient funds throw `InsufficientBalanceException`.
3. **Deterministic Lock Ordering (`Mockito InOrder`):** A reverse transfer (`ACC9000 -> ACC1000`) acquires `findByAccountNumberForUpdate("ACC1000")` strictly before `"ACC9000"`.
4. **Idempotency Short-Circuit:** Re-submitting an existing `transactionId` returns the existing `Transaction` with `0` balance mutations and `0` repository `save()` calls.
