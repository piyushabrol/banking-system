import { useEffect, useState } from 'react';
import { apiRequest, formatMoney, formatTime } from '../api';
import Pagination, { paginate } from '../components/Pagination';

function makeTxId() {
  return 'TXN_' + Date.now().toString(36).toUpperCase();
}

function generateAccountNumber() {
  return 'ACC' + Math.floor(10000 + Math.random() * 89999);
}

export default function CustomerPortal({ customer, accounts, recipients, onRefresh, notify }) {
  const myAccounts = accounts.filter((a) => a.customer?.id === customer.id);
  const totalBalance = myAccounts.reduce((sum, a) => sum + Number(a.balance || 0), 0);

  const [newAccBalance, setNewAccBalance] = useState('5000');
  const [lastCreatedAccount, setLastCreatedAccount] = useState(null);

  const [depAccount, setDepAccount] = useState('');
  const [depAmount, setDepAmount] = useState('1000');

  const [wdAccount, setWdAccount] = useState('');
  const [wdAmount, setWdAmount] = useState('500');

  const [txId, setTxId] = useState(makeTxId());
  const [lastTxId, setLastTxId] = useState('');
  const [fromAccount, setFromAccount] = useState('');
  const [toAccount, setToAccount] = useState('');
  const [trAmount, setTrAmount] = useState('250');

  const [history, setHistory] = useState([]);
  const [failedHistory, setFailedHistory] = useState([]);
  const [historyTab, setHistoryTab] = useState('success');

  // Pagination states
  const [accPage, setAccPage] = useState(1);
  const [accPageSize, setAccPageSize] = useState(5);
  const [successPage, setSuccessPage] = useState(1);
  const [successPageSize, setSuccessPageSize] = useState(10);
  const [failedPage, setFailedPage] = useState(1);
  const [failedPageSize, setFailedPageSize] = useState(10);

  useEffect(() => {
    if (myAccounts.length > 0) {
      if (!myAccounts.some((a) => a.accountNumber === depAccount)) {
        setDepAccount(myAccounts[0].accountNumber);
      }
      if (!myAccounts.some((a) => a.accountNumber === wdAccount)) {
        setWdAccount(myAccounts[0].accountNumber);
      }
      if (!myAccounts.some((a) => a.accountNumber === fromAccount)) {
        setFromAccount(myAccounts[0].accountNumber);
      }
    }
  }, [accounts, customer.id]);

  useEffect(() => {
    if (recipients.length > 0 && !toAccount) {
      const other = recipients.find((r) => r.accountNumber !== fromAccount) || recipients[0];
      setToAccount(other.accountNumber);
    }
  }, [recipients, fromAccount]);

  async function loadMyHistory() {
    try {
      const [successRows, failedRows] = await Promise.all([
        apiRequest(`/api/reports/customer-history/${customer.id}`),
        apiRequest(`/api/reports/customer-failed/${customer.id}`),
      ]);
      setHistory(successRows || []);
      setFailedHistory(failedRows || []);
    } catch {
      setHistory([]);
      setFailedHistory([]);
    }
  }

  useEffect(() => {
    loadMyHistory();
  }, [customer.id, accounts]);

  async function handleOpenAccount(e) {
    e.preventDefault();
    const generatedAccNo = generateAccountNumber();
    try {
      const created = await apiRequest('/api/accounts', {
        method: 'POST',
        body: JSON.stringify({
          accountNumber: generatedAccNo,
          balance: Number(newAccBalance),
          status: 'ACTIVE',
          customer: { id: customer.id },
        }),
      });
      setLastCreatedAccount({
        accountNumber: created.accountNumber || generatedAccNo,
        balance: created.balance ?? Number(newAccBalance),
      });
      notify(`Account ${created.accountNumber || generatedAccNo} created!`, 'success');
      await onRefresh();
    } catch (err) {
      notify(err.message, 'error');
    }
  }

  async function handleToggleStatus(acc) {
    const nextStatus = acc.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    try {
      await apiRequest(`/api/accounts/${encodeURIComponent(acc.accountNumber)}/status`, {
        method: 'PATCH',
        body: JSON.stringify({ status: nextStatus }),
      });
      notify(`Account ${acc.accountNumber} is now ${nextStatus}`, 'success');
      await onRefresh();
    } catch (err) {
      notify(err.message, 'error');
    }
  }

  async function handleDeposit(e) {
    e.preventDefault();
    try {
      const res = await apiRequest(`/api/accounts/${encodeURIComponent(depAccount)}/deposit`, {
        method: 'POST',
        body: JSON.stringify({ amount: Number(depAmount) }),
      });
      notify(`Deposited ${formatMoney(depAmount)} into ${depAccount} (Balance: ${formatMoney(res.balance)})`, 'success');
      await onRefresh();
      await loadMyHistory();
    } catch (err) {
      notify(err.message, 'error');
      await onRefresh();
      await loadMyHistory();
    }
  }

  async function handleWithdraw(e) {
    e.preventDefault();
    try {
      const res = await apiRequest(`/api/accounts/${encodeURIComponent(wdAccount)}/withdraw`, {
        method: 'POST',
        body: JSON.stringify({ amount: Number(wdAmount) }),
      });
      notify(`Withdrew ${formatMoney(wdAmount)} from ${wdAccount} (Balance: ${formatMoney(res.balance)})`, 'success');
      await onRefresh();
      await loadMyHistory();
    } catch (err) {
      notify(err.message, 'error');
      await onRefresh();
      await loadMyHistory();
    }
  }

  async function handleTransfer(e) {
    e.preventDefault();
    const submittedTxId = txId.trim();
    const wasAlreadyProcessed =
      history.some((h) => h.transactionId === submittedTxId) || submittedTxId === lastTxId;

    try {
      const res = await apiRequest('/api/transactions/transfer', {
        method: 'POST',
        body: JSON.stringify({
          transactionId: submittedTxId,
          fromAccountNumber: fromAccount,
          toAccountNumber: toAccount,
          amount: Number(trAmount),
        }),
      });
      if (wasAlreadyProcessed) {
        notify(
          `Duplicate TxID (${res.transactionId}): already processed for ${formatMoney(res.amount)} — no second debit occurred.`,
          'error'
        );
      } else {
        setLastTxId(submittedTxId);
        notify(`Sent ${formatMoney(trAmount)} from ${fromAccount} to ${toAccount} (${res.transactionId})`, 'success');
      }
      await onRefresh();
      await loadMyHistory();
    } catch (err) {
      notify(err.message, 'error');
      await onRefresh();
      await loadMyHistory();
    } finally {
      setTxId(makeTxId());
    }
  }

  const myAccountOptions = myAccounts.map((a) => (
    <option key={a.id} value={a.accountNumber}>
      {customer.name} - {a.accountNumber} ({a.status} • {formatMoney(a.balance)})
    </option>
  ));

  const allRecipientOptions = recipients.map((r) => (
    <option key={r.accountNumber} value={r.accountNumber}>
      {r.customerName} - {r.accountNumber}
    </option>
  ));

  const accountsPaged = paginate(myAccounts, accPage, accPageSize);
  const successPaged = paginate(history, successPage, successPageSize);
  const failedPaged = paginate(failedHistory, failedPage, failedPageSize);

  return (
    <div className="page-stack">
      {/* Customer Summary KPI Strip */}
      <div className="kpi-strip">
        <div className="kpi-box">
          <span className="kpi-label">Total Balance</span>
          <strong className="kpi-val">{formatMoney(totalBalance)}</strong>
        </div>
        <div className="kpi-box">
          <span className="kpi-label">My Accounts</span>
          <strong className="kpi-val">{myAccounts.length}</strong>
        </div>
        <div className="kpi-box">
          <span className="kpi-label">Successful Txns</span>
          <strong className="kpi-val text-ok">{history.length}</strong>
        </div>
        <div className="kpi-box">
          <span className="kpi-label">Failed Txns</span>
          <strong className="kpi-val text-err">{failedHistory.length}</strong>
        </div>
      </div>

      {/* My Accounts + Open New Account */}
      <div className="grid-2">
        <div className="card">
          <h3>My Accounts ({myAccounts.length})</h3>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Account Number</th>
                  <th>Balance</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {myAccounts.length === 0 ? (
                  <tr>
                    <td colSpan="4" className="muted">
                      You have no accounts yet. Create one on the right!
                    </td>
                  </tr>
                ) : (
                  accountsPaged.pageItems.map((a) => (
                    <tr key={a.id}>
                      <td className="mono"><strong>{a.accountNumber}</strong></td>
                      <td><strong>{formatMoney(a.balance)}</strong></td>
                      <td>
                        <span className={`tag ${a.status === 'ACTIVE' ? 'ok' : 'warn'}`}>
                          {a.status}
                        </span>
                      </td>
                      <td>
                        <button
                          type="button"
                          className="btn small"
                          onClick={() => handleToggleStatus(a)}
                        >
                          Set {a.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE'}
                        </button>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
          <Pagination
            totalItems={myAccounts.length}
            currentPage={accPage}
            pageSize={accPageSize}
            onPageChange={setAccPage}
            onPageSizeChange={setAccPageSize}
          />
        </div>

        <div className="card">
          <h3>Open New Account</h3>
          <p className="muted">A unique Account Number will be generated automatically after creation.</p>
          <form onSubmit={handleOpenAccount} className="form">
            <label>
              Initial Deposit (₹)
              <input
                type="number"
                step="0.01"
                min="0"
                value={newAccBalance}
                onChange={(e) => setNewAccBalance(e.target.value)}
                required
              />
            </label>
            <button type="submit" className="btn primary">Create Account</button>
          </form>

          {lastCreatedAccount && (
            <div className="created-account-banner">
              <span>
                <strong>Account Created!</strong> Account Number:{' '}
                <span className="mono"><strong>{lastCreatedAccount.accountNumber}</strong></span>
              </span>
              <span>Opening Balance: <strong>{formatMoney(lastCreatedAccount.balance)}</strong></span>
            </div>
          )}
        </div>
      </div>

      {/* Money Operations */}
      <div className="grid-3">
        <div className="card card-accent-green">
          <h3>Deposit Money</h3>
          <form onSubmit={handleDeposit} className="form">
            <label>
              My Account
              <select value={depAccount} onChange={(e) => setDepAccount(e.target.value)} required>
                {myAccounts.length === 0 ? <option value="">No accounts</option> : myAccountOptions}
              </select>
            </label>
            <label>
              Amount (₹)
              <input type="number" step="0.01" value={depAmount} onChange={(e) => setDepAmount(e.target.value)} required />
            </label>
            <button type="submit" className="btn success" disabled={myAccounts.length === 0}>Deposit</button>
          </form>
        </div>

        <div className="card card-accent-amber">
          <h3>Withdraw Money</h3>
          <form onSubmit={handleWithdraw} className="form">
            <label>
              My Account
              <select value={wdAccount} onChange={(e) => setWdAccount(e.target.value)} required>
                {myAccounts.length === 0 ? <option value="">No accounts</option> : myAccountOptions}
              </select>
            </label>
            <label>
              Amount (₹)
              <input type="number" step="0.01" value={wdAmount} onChange={(e) => setWdAmount(e.target.value)} required />
            </label>
            <button type="submit" className="btn warn" disabled={myAccounts.length === 0}>Withdraw</button>
          </form>
        </div>

        <div className="card card-accent-blue">
          <h3>Send Money (To Any Account)</h3>
          <form onSubmit={handleTransfer} className="form">
            <label>
              Transaction ID
              <div className="row">
                <input type="text" value={txId} onChange={(e) => setTxId(e.target.value)} required />
                <button type="button" className="btn small" onClick={() => setTxId(makeTxId())}>New</button>
                {lastTxId && (
                  <button type="button" className="btn small" onClick={() => setTxId(lastTxId)}>Same</button>
                )}
              </div>
            </label>
            <label>
              From (My Account)
              <select value={fromAccount} onChange={(e) => setFromAccount(e.target.value)} required>
                {myAccounts.length === 0 ? <option value="">No accounts</option> : myAccountOptions}
              </select>
            </label>
            <label>
              To (Any Bank Account)
              <select value={toAccount} onChange={(e) => setToAccount(e.target.value)} required>
                {recipients.length === 0 ? <option value="">No recipient accounts</option> : allRecipientOptions}
              </select>
            </label>
            <label>
              Amount (₹)
              <input type="number" step="0.01" value={trAmount} onChange={(e) => setTrAmount(e.target.value)} required />
            </label>
            <button type="submit" className="btn primary" disabled={myAccounts.length === 0}>Send Money</button>
          </form>
        </div>
      </div>

      {/* Customer Transaction History (Success + Failed Tabs) */}
      <div className="card">
        <div className="card-top">
          <h3>My Transactions</h3>
          <div className="tabs" style={{ marginBottom: 0 }}>
            <button
              type="button"
              className={`tab ${historyTab === 'success' ? 'active' : ''}`}
              onClick={() => {
                setHistoryTab('success');
                setSuccessPage(1);
              }}
            >
              Successful ({history.length})
            </button>
            <button
              type="button"
              className={`tab ${historyTab === 'failed' ? 'active' : ''}`}
              onClick={() => {
                setHistoryTab('failed');
                setFailedPage(1);
              }}
            >
              Failed ({failedHistory.length})
            </button>
          </div>
        </div>

        {historyTab === 'success' && (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>My Account</th>
                    <th>Tx ID</th>
                    <th>Type</th>
                    <th>Direction</th>
                    <th>From → To</th>
                    <th>Amount</th>
                    <th>Status</th>
                    <th>Time</th>
                  </tr>
                </thead>
                <tbody>
                  {history.length === 0 ? (
                    <tr><td colSpan="8" className="muted">No successful transactions yet for {customer.name}.</td></tr>
                  ) : (
                    successPaged.pageItems.map((row, idx) => (
                      <tr key={idx}>
                        <td className="mono">{row.customerAccount}</td>
                        <td className="mono">{row.transactionId}</td>
                        <td>{row.transactionType}</td>
                        <td>{row.flowDirection}</td>
                        <td className="mono">{row.sourceAccount || '-'} → {row.destinationAccount || '-'}</td>
                        <td><strong>{formatMoney(row.amount)}</strong></td>
                        <td><span className="tag ok">{row.status}</span></td>
                        <td className="mono">{formatTime(row.createdAt)}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
            <Pagination
              totalItems={history.length}
              currentPage={successPage}
              pageSize={successPageSize}
              onPageChange={setSuccessPage}
              onPageSizeChange={setSuccessPageSize}
            />
          </>
        )}

        {historyTab === 'failed' && (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Action</th>
                    <th>From → To</th>
                    <th>Category</th>
                    <th>Failure Reason</th>
                    <th>Tx ID</th>
                    <th>Time</th>
                  </tr>
                </thead>
                <tbody>
                  {failedHistory.length === 0 ? (
                    <tr><td colSpan="6" className="muted">No failed transactions for {customer.name}.</td></tr>
                  ) : (
                    failedPaged.pageItems.map((row) => (
                      <tr key={row.id}>
                        <td><strong>{row.action}</strong></td>
                        <td className="mono">{row.sourceAccount || '-'} → {row.destinationAccount || '-'}</td>
                        <td><span className="tag err">{row.errorCategory}</span></td>
                        <td>{row.reason}</td>
                        <td className="mono">{row.transactionId || '-'}</td>
                        <td className="mono">{formatTime(row.createdAt)}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
            <Pagination
              totalItems={failedHistory.length}
              currentPage={failedPage}
              pageSize={failedPageSize}
              onPageChange={setFailedPage}
              onPageSizeChange={setFailedPageSize}
            />
          </>
        )}
      </div>
    </div>
  );
}
