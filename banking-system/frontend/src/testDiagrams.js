// Data for the 5 mandatory test case sequence diagrams (kind: ok | wait | err | info)

export const TEST_DIAGRAMS = {
  1: {
    summary:
      'Two threads race to withdraw from the same ₹10,000 account. PESSIMISTIC_WRITE (SELECT … FOR UPDATE) serialises them.',
    expected:
      'Exactly ONE withdrawal succeeds (final balance ₹3,000 if ₹7,000 wins, or ₹5,000 if ₹5,000 wins). Balance never goes negative.',
    actors: ['Thread A\nwithdraw ₹7,000', 'Thread B\nwithdraw ₹5,000', 'AccountService', 'MySQL\naccount row'],
    steps: [
      { from: 0, to: 2, label: 'withdrawMoney(₹7,000)' },
      { from: 1, to: 2, label: 'withdrawMoney(₹5,000)' },
      { from: 2, to: 3, label: 'A: SELECT … FOR UPDATE\n(row lock acquired)', kind: 'ok' },
      { from: 2, to: 3, label: 'B: SELECT … FOR UPDATE\n(waits for lock)', kind: 'wait' },
      { from: 3, to: 3, label: 'Row is locked by A – B is blocked', kind: 'wait' },
      { from: 2, to: 3, label: 'A: balance 10,000 → 3,000\nCOMMIT', kind: 'ok' },
      { from: 3, to: 2, label: 'lock released → B continues', kind: 'ok' },
      { from: 2, to: 1, label: 'B: 3,000 < 5,000\nInsufficientBalanceException', kind: 'err' },
      { from: 2, to: 0, label: 'A: success (balance ₹3,000)', kind: 'ok' },
      { from: 3, to: 3, label: 'Exactly 1 success • balance never negative', kind: 'info' },
    ],
  },

  2: {
    summary:
      'A→B and B→A transfers fire at the same instant. Accounts are always locked in sorted order, so no circular wait can form.',
    expected:
      'Both transfers commit with zero deadlocks. Final balances: A = ₹4,500 and B = ₹5,500 (from ₹5,000 each).',
    actors: ['Thread 1\ntransfer A → B ₹1,000', 'Thread 2\ntransfer B → A ₹500', 'TransactionService', 'MySQL\nrows A and B'],
    steps: [
      { from: 0, to: 2, label: 'transferMoney(A → B)' },
      { from: 1, to: 2, label: 'transferMoney(B → A)' },
      { from: 2, to: 2, label: 'Sort account numbers → ALWAYS lock A first, then B', kind: 'info' },
      { from: 2, to: 3, label: 'T1: lock A, then lock B', kind: 'ok' },
      { from: 2, to: 3, label: 'T2: lock A → waits (same order)', kind: 'wait' },
      { from: 2, to: 3, label: 'T1: update both rows\nCOMMIT', kind: 'ok' },
      { from: 3, to: 2, label: 'locks released', kind: 'ok' },
      { from: 2, to: 3, label: 'T2: lock A, lock B\nupdate rows, COMMIT', kind: 'ok' },
      { from: 2, to: 0, label: 'T1 success', kind: 'ok' },
      { from: 2, to: 1, label: 'T2 success', kind: 'ok' },
      { from: 3, to: 3, label: 'No circular wait → NO deadlock', kind: 'info' },
    ],
  },

  3: {
    summary:
      'Five concurrent requests carry the SAME transactionId. The first one wins; the rest detect the committed record and return it.',
    expected:
      'Money moves only once: source is debited ₹500 a single time and exactly one transaction row exists for the ID.',
    actors: ['5 threads\nsame transactionId', 'TransactionService', 'MySQL\naccount rows', 'transactions table\nUNIQUE(transaction_id)'],
    steps: [
      { from: 0, to: 1, label: '5× transferMoney(txId = IDEM_1)' },
      { from: 1, to: 2, label: 'Thread #1: lock accounts', kind: 'ok' },
      { from: 1, to: 2, label: 'Threads #2–#5: wait for lock', kind: 'wait' },
      { from: 1, to: 3, label: '#1: INSERT txId, debit ₹500\nCOMMIT', kind: 'ok' },
      { from: 2, to: 1, label: 'locks released one by one', kind: 'ok' },
      { from: 1, to: 3, label: '#2–#5: findByTransactionId(txId)\n→ already exists', kind: 'ok' },
      { from: 1, to: 0, label: 'return the SAME transaction\n(no second debit)', kind: 'ok' },
      { from: 3, to: 3, label: 'UNIQUE constraint = final safety net', kind: 'info' },
    ],
  },

  4: {
    summary:
      'A withdrawal larger than the balance is rejected. The money change rolls back, but the failure is still audited in a separate transaction.',
    expected:
      'HTTP 400 "Insufficient balance", balance unchanged (₹500), and FAILED rows saved in transaction_audit + failed_transaction.',
    actors: ['Client', 'AccountService', 'MySQL\n(main transaction)', 'Audit service\n(REQUIRES_NEW)'],
    steps: [
      { from: 0, to: 1, label: 'withdraw ₹2,000\n(balance is ₹500)' },
      { from: 1, to: 2, label: 'SELECT … FOR UPDATE', kind: 'ok' },
      { from: 2, to: 1, label: 'balance 500 < 2,000', kind: 'err' },
      { from: 1, to: 2, label: 'ROLLBACK main transaction', kind: 'err' },
      { from: 1, to: 3, label: 'record FAILED audit +\nfailed_transaction', kind: 'ok' },
      { from: 3, to: 2, label: 'commit in a NEW transaction', kind: 'ok' },
      { from: 1, to: 0, label: 'HTTP 400 Insufficient balance', kind: 'err' },
      { from: 2, to: 2, label: 'Balance still ₹500 • failure audit persisted', kind: 'info' },
    ],
  },

  5: {
    summary:
      'Custom exceptions are translated into the right HTTP status by GlobalExceptionHandler.',
    expected:
      'Unknown account → HTTP 404 (AccountNotFoundException). Inactive account → HTTP 400 (InvalidTransactionException).',
    actors: ['Client', 'AccountController', 'AccountService', 'GlobalExceptionHandler'],
    steps: [
      { from: 0, to: 1, label: 'POST /accounts/INVALID_ACC/deposit' },
      { from: 1, to: 2, label: 'depositMoney()' },
      { from: 2, to: 3, label: 'throw AccountNotFoundException', kind: 'err' },
      { from: 3, to: 0, label: 'HTTP 404 "Account not found"', kind: 'err' },
      { from: 0, to: 1, label: 'POST /accounts/{INACTIVE}/deposit' },
      { from: 1, to: 2, label: 'depositMoney()' },
      { from: 2, to: 3, label: 'throw InvalidTransactionException', kind: 'err' },
      { from: 3, to: 0, label: 'HTTP 400 "inactive account"', kind: 'err' },
      { from: 3, to: 3, label: 'Both failures are logged + audited with errorCategory', kind: 'info' },
    ],
  },
};
