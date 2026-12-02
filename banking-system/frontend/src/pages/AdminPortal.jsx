import { useEffect, useState } from 'react';
import { apiRequest, formatMoney, formatTime } from '../api';
import AccountsPage from './AccountsPage';

export default function AdminPortal({
  customers,
  accounts,
  transactions,
  audits,
  failedTransactions,
  onRefresh,
  notify,
}) {
  const [adminTab, setAdminTab] = useState('reports');

  // 5 SQL Reports state
  const [topAccounts, setTopAccounts] = useState([]);
  const [failedByReason, setFailedByReason] = useState([]);
  const [dailyVolume, setDailyVolume] = useState([]);
  const [activeAccounts, setActiveAccounts] = useState([]);
  const [minN, setMinN] = useState(1);
  const [selectedCustomerId, setSelectedCustomerId] = useState('');
  const [customerHistory, setCustomerHistory] = useState([]);

  useEffect(() => {
    if (customers.length > 0 && !selectedCustomerId) {
      setSelectedCustomerId(String(customers[0].id));
    }
  }, [customers]);

  useEffect(() => {
    loadAll5Reports();
  }, [transactions, failedTransactions]);

  useEffect(() => {
    if (selectedCustomerId) {
      loadCustomerHistoryReport(selectedCustomerId);
    }
  }, [selectedCustomerId, transactions]);

  async function loadAll5Reports(customN = minN) {
    try {
      const [r1, r2, r3, r4] = await Promise.all([
        apiRequest('/api/reports/top-accounts'),
        apiRequest('/api/reports/failed-by-reason'),
        apiRequest('/api/reports/daily-volume'),
        apiRequest(`/api/reports/active-accounts?minTransactions=${encodeURIComponent(customN)}`),
      ]);
      setTopAccounts(r1 || []);
      setFailedByReason(r2 || []);
      setDailyVolume(r3 || []);
      setActiveAccounts(r4 || []);
    } catch {
      // Keep quiet on empty DB
    }
  }

  async function loadCustomerHistoryReport(custId) {
    if (!custId) return;
    try {
      const r5 = await apiRequest(`/api/reports/customer-history/${encodeURIComponent(custId)}`);
      setCustomerHistory(r5 || []);
    } catch {
      setCustomerHistory([]);
    }
  }

  const totalLiquidity = accounts.reduce((sum, a) => sum + Number(a.balance || 0), 0);

  return (
    <div className="page-stack">
      <div className="kpi-strip">
        <div className="kpi-box">
          <span className="kpi-label">Customers</span>
          <strong className="kpi-val">{customers.length}</strong>
        </div>
        <div className="kpi-box">
          <span className="kpi-label">Accounts</span>
          <strong className="kpi-val">{accounts.length}</strong>
        </div>
        <div className="kpi-box">
          <span className="kpi-label">Bank Liquidity</span>
          <strong className="kpi-val">{formatMoney(totalLiquidity)}</strong>
        </div>
        <div className="kpi-box">
          <span className="kpi-label">Successful / Failed</span>
          <strong className="kpi-val">
            <span className="text-ok">{transactions.length}</span> / <span className="text-err">{failedTransactions.length}</span>
          </strong>
        </div>
      </div>

      <div className="tabs">
        <button type="button" className={`tab ${adminTab === 'reports' ? 'active' : ''}`} onClick={() => setAdminTab('reports')}>
          5 Volume &amp; SQL Reports
        </button>
        <button type="button" className={`tab ${adminTab === 'manage' ? 'active' : ''}`} onClick={() => setAdminTab('manage')}>
          Manage Customers &amp; Accounts
        </button>
        <button type="button" className={`tab ${adminTab === 'audit' ? 'active' : ''}`} onClick={() => setAdminTab('audit')}>
          All Transactions &amp; Audit
        </button>
      </div>

      {/* ADMIN TAB 1: ALL 5 VOLUME & SQL REPORTS */}
      {adminTab === 'reports' && (
        <div className="page-stack">
          <div className="card report-card">
            <div className="card-top">
              <div>
                <h3>1. Top 10 Accounts by Transaction Volume</h3>
                <p className="muted">Highest total monetary volume across deposits, withdrawals &amp; transfers</p>
              </div>
              <span className="tag ok">SQL Report #1</span>
            </div>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>#</th>
                    <th>Account Number</th>
                    <th>Customer Name</th>
                    <th>Transactions</th>
                    <th>Total Volume</th>
                  </tr>
                </thead>
                <tbody>
                  {topAccounts.length === 0 ? (
                    <tr><td colSpan="5" className="muted">No transaction volume data yet.</td></tr>
                  ) : (
                    topAccounts.map((r, i) => (
                      <tr key={i}>
                        <td>{i + 1}</td>
                        <td className="mono"><strong>{r.accountNumber}</strong></td>
                        <td>{r.customerName}</td>
                        <td>{r.transactionCount}</td>
                        <td><strong>{formatMoney(r.totalVolume)}</strong></td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>

          <div className="card report-card">
            <div className="card-top">
              <div>
                <h3>2. Failed Transactions Grouped by Reason</h3>
                <p className="muted">Operational failures categorized by error type and share percentage</p>
              </div>
              <span className="tag err">SQL Report #2</span>
            </div>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Error Category</th>
                    <th>Failure Reason</th>
                    <th>Failure Count</th>
                    <th>Share (%)</th>
                  </tr>
                </thead>
                <tbody>
                  {failedByReason.length === 0 ? (
                    <tr><td colSpan="4" className="muted">No failed transactions recorded.</td></tr>
                  ) : (
                    failedByReason.map((r, i) => (
                      <tr key={i}>
                        <td><span className="tag err">{r.errorCategory}</span></td>
                        <td>{r.reason}</td>
                        <td><strong>{r.failureCount}</strong></td>
                        <td>{r.percentageOfFailures}%</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>

          <div className="card report-card">
            <div className="card-top">
              <div>
                <h3>3. Daily Transaction Amount by Type</h3>
                <p className="muted">Day-wise breakdown of successful transaction count and total amount</p>
              </div>
              <span className="tag ok">SQL Report #3</span>
            </div>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Date</th>
                    <th>Transaction Type</th>
                    <th>Count</th>
                    <th>Total Amount</th>
                    <th>Average Amount</th>
                  </tr>
                </thead>
                <tbody>
                  {dailyVolume.length === 0 ? (
                    <tr><td colSpan="5" className="muted">No daily volume data yet.</td></tr>
                  ) : (
                    dailyVolume.map((r, i) => (
                      <tr key={i}>
                        <td className="mono">{r.transactionDate}</td>
                        <td><span className="tag warn">{r.transactionType}</span></td>
                        <td>{r.transactionCount}</td>
                        <td><strong>{formatMoney(r.totalAmount)}</strong></td>
                        <td className="mono">{formatMoney(r.averageAmount)}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>

          <div className="card report-card">
            <div className="card-top">
              <div>
                <h3>4. Accounts with &gt; N Transactions</h3>
                <p className="muted">High-activity accounts exceeding the selected transaction threshold</p>
              </div>
              <div className="row">
                <label className="inline-label" htmlFor="admin-min-n">Min Txns (N):</label>
                <input
                  id="admin-min-n"
                  type="number"
                  min="0"
                  style={{ width: '76px' }}
                  value={minN}
                  onChange={(e) => setMinN(Number(e.target.value))}
                />
                <button type="button" className="btn small primary" onClick={() => loadAll5Reports(minN)}>
                  Apply
                </button>
              </div>
            </div>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Account Number</th>
                    <th>Customer</th>
                    <th>Total Txns</th>
                    <th>Total Debited</th>
                    <th>Total Credited</th>
                  </tr>
                </thead>
                <tbody>
                  {activeAccounts.length === 0 ? (
                    <tr><td colSpan="5" className="muted">No accounts found with &gt; {minN} transactions.</td></tr>
                  ) : (
                    activeAccounts.map((r, i) => (
                      <tr key={i}>
                        <td className="mono"><strong>{r.accountNumber}</strong></td>
                        <td>{r.customerName}</td>
                        <td><strong>{r.totalTransactions}</strong></td>
                        <td>{formatMoney(r.totalDebited)}</td>
                        <td>{formatMoney(r.totalCredited)}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>

          <div className="card report-card">
            <div className="card-top">
              <div>
                <h3>5. Complete Transaction History for a Customer</h3>
                <p className="muted">End-to-end joined customer ledger with direction and audit reason</p>
              </div>
              <select value={selectedCustomerId} onChange={(e) => setSelectedCustomerId(e.target.value)}>
                {customers.length === 0 && <option value="">No customers</option>}
                {customers.map((c) => (
                  <option key={c.id} value={c.id}>{c.name} ({c.email})</option>
                ))}
              </select>
            </div>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Account</th>
                    <th>Tx ID</th>
                    <th>Type</th>
                    <th>Direction</th>
                    <th>From → To</th>
                    <th>Amount</th>
                    <th>Audit Reason</th>
                    <th>Time</th>
                  </tr>
                </thead>
                <tbody>
                  {customerHistory.length === 0 ? (
                    <tr><td colSpan="8" className="muted">No transactions for selected customer.</td></tr>
                  ) : (
                    customerHistory.map((row, i) => (
                      <tr key={i}>
                        <td className="mono">{row.customerAccount}</td>
                        <td className="mono">{row.transactionId}</td>
                        <td>{row.transactionType}</td>
                        <td>{row.flowDirection}</td>
                        <td className="mono">{row.sourceAccount || '-'} → {row.destinationAccount || '-'}</td>
                        <td><strong>{formatMoney(row.amount)}</strong></td>
                        <td>{row.auditReason || '-'}</td>
                        <td className="mono">{formatTime(row.createdAt)}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* ADMIN TAB 2: MANAGE CUSTOMERS & ACCOUNTS */}
      {adminTab === 'manage' && (
        <AccountsPage
          customers={customers}
          accounts={accounts}
          onRefresh={onRefresh}
          notify={notify}
        />
      )}

      {/* ADMIN TAB 3: ALL TRANSACTIONS & AUDIT */}
      {adminTab === 'audit' && (
        <div className="page-stack">
          <div className="card">
            <h3>All Ledger Transactions ({transactions.length})</h3>
            <div className="table-wrap">
              <table>
                <thead><tr><th>Tx ID</th><th>Type</th><th>From → To</th><th>Amount</th><th>Status</th><th>Time</th></tr></thead>
                <tbody>
                  {transactions.length === 0 ? <tr><td colSpan="6" className="muted">No transactions</td></tr> : transactions.slice(0, 30).map((t) => (
                    <tr key={t.id}>
                      <td className="mono">{t.transactionId}</td>
                      <td>{t.type}</td>
                      <td className="mono">{t.sourceAccount?.accountNumber || '-'} → {t.destinationAccount?.accountNumber || '-'}</td>
                      <td><strong>{formatMoney(t.amount)}</strong></td>
                      <td><span className="tag ok">{t.status}</span></td>
                      <td className="mono">{formatTime(t.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          <div className="grid-2">
            <div className="card">
              <h3>Audit Trail ({audits.length})</h3>
              <div className="table-wrap">
                <table>
                  <thead><tr><th>Action</th><th>Status</th><th>Reason</th><th>Time</th></tr></thead>
                  <tbody>
                    {audits.length === 0 ? <tr><td colSpan="4" className="muted">No audits</td></tr> : audits.slice(0, 20).map((a) => (
                      <tr key={a.id}>
                        <td>{a.action}</td>
                        <td><span className={`tag ${a.status === 'SUCCESS' ? 'ok' : 'err'}`}>{a.status}</span></td>
                        <td>{a.reason}</td>
                        <td className="mono">{formatTime(a.timestamp)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>

            <div className="card">
              <h3>Failed Transactions ({failedTransactions.length})</h3>
              <div className="table-wrap">
                <table>
                  <thead><tr><th>Action</th><th>Category</th><th>Reason</th><th>Time</th></tr></thead>
                  <tbody>
                    {failedTransactions.length === 0 ? <tr><td colSpan="4" className="muted">No failures</td></tr> : failedTransactions.slice(0, 20).map((f) => (
                      <tr key={f.id}>
                        <td>{f.action}</td>
                        <td><span className="tag err">{f.errorCategory}</span></td>
                        <td>{f.reason}</td>
                        <td className="mono">{formatTime(f.createdAt)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
