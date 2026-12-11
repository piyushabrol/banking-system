import { useEffect, useState } from 'react';
import { apiRequest, formatMoney, formatTime } from '../api';
import BenchmarkPanel from '../components/BenchmarkPanel';
import Pagination, { paginate } from '../components/Pagination';
import SequenceDiagram from '../components/SequenceDiagram';
import { TEST_DIAGRAMS } from '../testDiagrams';
import AccountsPage from './AccountsPage';

const REPORT_OPTIONS = [
  { value: 'top-accounts', label: '1. Top 10 Accounts by Transaction Volume' },
  { value: 'failed-by-reason', label: '2. Failed Transactions Grouped by Reason' },
  { value: 'daily-volume', label: '3. Daily Transaction Amount by Type' },
  { value: 'active-accounts', label: '4. Accounts with > N Transactions' },
  { value: 'customer-history', label: '5. Complete Transaction History for a Customer' },
];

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

  // On-demand SQL Reports state
  const [selectedReport, setSelectedReport] = useState('');
  const [reportLoading, setReportLoading] = useState(false);
  const [topAccounts, setTopAccounts] = useState([]);
  const [failedByReason, setFailedByReason] = useState([]);
  const [dailyVolume, setDailyVolume] = useState([]);
  const [activeAccounts, setActiveAccounts] = useState([]);
  const [minN, setMinN] = useState(1);
  const [selectedCustomerId, setSelectedCustomerId] = useState('');
  const [customerHistory, setCustomerHistory] = useState([]);

  // Pagination state
  const [reportPage, setReportPage] = useState(1);
  const [reportPageSize, setReportPageSize] = useState(10);
  const [txPage, setTxPage] = useState(1);
  const [txPageSize, setTxPageSize] = useState(10);
  const [auditPage, setAuditPage] = useState(1);
  const [auditPageSize, setAuditPageSize] = useState(10);
  const [failPage, setFailPage] = useState(1);
  const [failPageSize, setFailPageSize] = useState(10);

  // 5 Live Test Cases state
  const [testResults, setTestResults] = useState({});
  const [runningAll, setRunningAll] = useState(false);
  const [selectedDiagramId, setSelectedDiagramId] = useState(1);

  useEffect(() => {
    if (customers.length > 0 && !selectedCustomerId) {
      setSelectedCustomerId(String(customers[0].id));
    }
  }, [customers]);

  async function fetchSelectedReport(reportKey = selectedReport, customN = minN, custId = selectedCustomerId) {
    if (!reportKey) return;
    setReportLoading(true);
    try {
      if (reportKey === 'top-accounts') {
        setTopAccounts((await apiRequest('/api/reports/top-accounts')) || []);
      } else if (reportKey === 'failed-by-reason') {
        setFailedByReason((await apiRequest('/api/reports/failed-by-reason')) || []);
      } else if (reportKey === 'daily-volume') {
        setDailyVolume((await apiRequest('/api/reports/daily-volume')) || []);
      } else if (reportKey === 'active-accounts') {
        setActiveAccounts(
          (await apiRequest(`/api/reports/active-accounts?minTransactions=${encodeURIComponent(customN)}`)) || []
        );
      } else if (reportKey === 'customer-history') {
        if (!custId) {
          setCustomerHistory([]);
        } else {
          setCustomerHistory(
            (await apiRequest(`/api/reports/customer-history/${encodeURIComponent(custId)}`)) || []
          );
        }
      }
    } catch (err) {
      notify(err.message, 'error');
    } finally {
      setReportLoading(false);
    }
  }

  useEffect(() => {
    setReportPage(1);
    if (selectedReport) {
      fetchSelectedReport(selectedReport, minN, selectedCustomerId);
    }
  }, [selectedReport]);

  useEffect(() => {
    if (selectedReport === 'customer-history' && selectedCustomerId) {
      setReportPage(1);
      fetchSelectedReport('customer-history', minN, selectedCustomerId);
    }
  }, [selectedCustomerId]);

  // ---- 5 Mandatory Live Test Cases ----
  function setTestStatus(id, status, detail) {
    setTestResults((prev) => ({ ...prev, [id]: { status, detail } }));
  }

  async function ensureCustomer() {
    if (customers.length > 0) return customers[0].id;
    const created = await apiRequest('/api/customers', {
      method: 'POST',
      body: JSON.stringify({ name: 'Test Runner User', email: `test_${Date.now()}@example.com` }),
    });
    return created.id;
  }

  async function createTestAccount(custId, prefix, balance, status = 'ACTIVE') {
    const accountNumber = `${prefix}_${Date.now().toString(36).slice(-4)}${Math.floor(10 + Math.random() * 89)}`;
    return apiRequest('/api/accounts', {
      method: 'POST',
      body: JSON.stringify({ accountNumber, balance, status, customer: { id: custId } }),
    });
  }

  async function runTest1() {
    setTestStatus(1, 'RUNNING', 'Running concurrent withdrawals...');
    try {
      const custId = await ensureCustomer();
      const acc = await createTestAccount(custId, 'WD10K', 10000);
      const [r1, r2] = await Promise.allSettled([
        apiRequest(`/api/accounts/${acc.accountNumber}/withdraw`, { method: 'POST', body: JSON.stringify({ amount: 7000 }) }),
        apiRequest(`/api/accounts/${acc.accountNumber}/withdraw`, { method: 'POST', body: JSON.stringify({ amount: 5000 }) }),
      ]);
      const all = await apiRequest('/api/accounts');
      const finalBal = Number(all.find((a) => a.accountNumber === acc.accountNumber)?.balance ?? -1);
      const okCount = [r1, r2].filter((r) => r.status === 'fulfilled').length;
      const passed = okCount === 1 && finalBal >= 0;
      setTestStatus(1, passed ? 'PASS' : 'FAIL', `Account ${acc.accountNumber} | Success: ${okCount}/2 | Final Balance: ${formatMoney(finalBal)}`);
      await onRefresh();
    } catch (err) {
      setTestStatus(1, 'FAIL', err.message);
    }
  }

  async function runTest2() {
    setTestStatus(2, 'RUNNING', 'Testing A->B and B->A simultaneously...');
    try {
      const custId = await ensureCustomer();
      const accA = await createTestAccount(custId, 'DLA', 5000);
      const accB = await createTestAccount(custId, 'DLB', 5000);
      const tag = Date.now().toString(36);
      const [r1, r2] = await Promise.allSettled([
        apiRequest('/api/transactions/transfer', {
          method: 'POST',
          body: JSON.stringify({ transactionId: `DL1_${tag}`, fromAccountNumber: accA.accountNumber, toAccountNumber: accB.accountNumber, amount: 1000 }),
        }),
        apiRequest('/api/transactions/transfer', {
          method: 'POST',
          body: JSON.stringify({ transactionId: `DL2_${tag}`, fromAccountNumber: accB.accountNumber, toAccountNumber: accA.accountNumber, amount: 500 }),
        }),
      ]);
      const all = await apiRequest('/api/accounts');
      const balA = Number(all.find((a) => a.accountNumber === accA.accountNumber)?.balance ?? 0);
      const balB = Number(all.find((a) => a.accountNumber === accB.accountNumber)?.balance ?? 0);
      const passed = r1.status === 'fulfilled' && r2.status === 'fulfilled' && balA === 4500 && balB === 5500;
      setTestStatus(2, passed ? 'PASS' : 'FAIL', `${accA.accountNumber}: ${formatMoney(balA)}, ${accB.accountNumber}: ${formatMoney(balB)}`);
      await onRefresh();
    } catch (err) {
      setTestStatus(2, 'FAIL', err.message);
    }
  }

  async function runTest3() {
    setTestStatus(3, 'RUNNING', 'Sending 5 duplicate requests...');
    try {
      const custId = await ensureCustomer();
      const accA = await createTestAccount(custId, 'IDA', 5000);
      const accB = await createTestAccount(custId, 'IDB', 1000);
      const txId = `IDEM_${Date.now().toString(36)}`;
      await Promise.allSettled(
        Array.from({ length: 5 }, () =>
          apiRequest('/api/transactions/transfer', {
            method: 'POST',
            body: JSON.stringify({ transactionId: txId, fromAccountNumber: accA.accountNumber, toAccountNumber: accB.accountNumber, amount: 500 }),
          })
        )
      );
      const all = await apiRequest('/api/accounts');
      const balA = Number(all.find((a) => a.accountNumber === accA.accountNumber)?.balance ?? 0);
      const balB = Number(all.find((a) => a.accountNumber === accB.accountNumber)?.balance ?? 0);
      const passed = balA === 4500 && balB === 1500;
      setTestStatus(3, passed ? 'PASS' : 'FAIL', `TxID ${txId} | ${accA.accountNumber}: ${formatMoney(balA)}, ${accB.accountNumber}: ${formatMoney(balB)}`);
      await onRefresh();
    } catch (err) {
      setTestStatus(3, 'FAIL', err.message);
    }
  }

  async function runTest4() {
    setTestStatus(4, 'RUNNING', 'Testing insufficient balance rollback...');
    try {
      const custId = await ensureCustomer();
      const acc = await createTestAccount(custId, 'INS', 500);
      let failedStatus = 0;
      let errMsg = '';
      try {
        await apiRequest(`/api/accounts/${acc.accountNumber}/withdraw`, {
          method: 'POST',
          body: JSON.stringify({ amount: 2000 }),
        });
      } catch (err) {
        failedStatus = err.status;
        errMsg = err.message;
      }
      const all = await apiRequest('/api/accounts');
      const bal = Number(all.find((a) => a.accountNumber === acc.accountNumber)?.balance ?? -1);
      const passed = failedStatus === 400 && bal === 500;
      setTestStatus(4, passed ? 'PASS' : 'FAIL', `HTTP ${failedStatus}: "${errMsg}" | Balance kept intact: ${formatMoney(bal)}`);
      await onRefresh();
    } catch (err) {
      setTestStatus(4, 'FAIL', err.message);
    }
  }

  async function runTest5() {
    setTestStatus(5, 'RUNNING', 'Testing custom exception mappings...');
    try {
      let notFoundStatus = 0;
      let inactiveStatus = 0;
      try {
        await apiRequest('/api/accounts/INVALID_ACC_999/deposit', { method: 'POST', body: JSON.stringify({ amount: 100 }) });
      } catch (err) {
        notFoundStatus = err.status;
      }
      const custId = await ensureCustomer();
      const acc = await createTestAccount(custId, 'VAL', 1000, 'INACTIVE');
      try {
        await apiRequest(`/api/accounts/${acc.accountNumber}/deposit`, { method: 'POST', body: JSON.stringify({ amount: 100 }) });
      } catch (err) {
        inactiveStatus = err.status;
      }
      const passed = notFoundStatus === 404 && inactiveStatus === 400;
      setTestStatus(5, passed ? 'PASS' : 'FAIL', `Missing Account -> HTTP ${notFoundStatus}, Inactive Account -> HTTP ${inactiveStatus}`);
      await onRefresh();
    } catch (err) {
      setTestStatus(5, 'FAIL', err.message);
    }
  }

  async function runAllTests() {
    setRunningAll(true);
    await runTest1();
    await runTest2();
    await runTest3();
    await runTest4();
    await runTest5();
    if (selectedReport) {
      await fetchSelectedReport(selectedReport, minN, selectedCustomerId);
    }
    setRunningAll(false);
  }

  const testCases = [
    { id: 1, title: '1. Concurrent Withdrawals (₹10,000 → ₹7,000 & ₹5,000)', fn: runTest1 },
    { id: 2, title: '2. Deadlock Prevention (Simultaneous A → B & B → A)', fn: runTest2 },
    { id: 3, title: '3. Idempotency Burst (5x Same Transaction ID)', fn: runTest3 },
    { id: 4, title: '4. Insufficient Balance Rollback & Audit', fn: runTest4 },
    { id: 5, title: '5. Custom Exceptions (404 AccountNotFound & 400 Inactive)', fn: runTest5 },
  ];

  const totalLiquidity = accounts.reduce((sum, a) => sum + Number(a.balance || 0), 0);

  const topAccountsPaged = paginate(topAccounts, reportPage, reportPageSize);
  const failedByReasonPaged = paginate(failedByReason, reportPage, reportPageSize);
  const dailyVolumePaged = paginate(dailyVolume, reportPage, reportPageSize);
  const activeAccountsPaged = paginate(activeAccounts, reportPage, reportPageSize);
  const customerHistoryPaged = paginate(customerHistory, reportPage, reportPageSize);

  const txPaged = paginate(transactions, txPage, txPageSize);
  const auditPaged = paginate(audits, auditPage, auditPageSize);
  const failedPaged = paginate(failedTransactions, failPage, failPageSize);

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
        <button type="button" className={`tab ${adminTab === 'benchmark' ? 'active' : ''}`} onClick={() => setAdminTab('benchmark')}>
          50,000 Txns Benchmark &amp; Graphs
        </button>
        <button type="button" className={`tab ${adminTab === 'tests' ? 'active' : ''}`} onClick={() => setAdminTab('tests')}>
          5 Live Test Cases
        </button>
        <button type="button" className={`tab ${adminTab === 'manage' ? 'active' : ''}`} onClick={() => setAdminTab('manage')}>
          Manage Customers &amp; Accounts
        </button>
        <button type="button" className={`tab ${adminTab === 'audit' ? 'active' : ''}`} onClick={() => setAdminTab('audit')}>
          All Transactions &amp; Audit
        </button>
      </div>

      {/* ADMIN TAB: 50,000 TRANSACTIONS BENCHMARK & GRAPHS */}
      {adminTab === 'benchmark' && (
        <BenchmarkPanel onRefresh={onRefresh} notify={notify} />
      )}

      {/* ADMIN TAB 1: ON-DEMAND 5 VOLUME & SQL REPORTS */}
      {adminTab === 'reports' && (
        <div className="page-stack">
          <div className="card">
            <div className="report-selector-bar">
              <div>
                <h3 style={{ marginBottom: 4 }}>5 Volume &amp; SQL Reports (On-Demand)</h3>
                <p className="muted">Choose a report from the dropdown so only that SQL query runs against MySQL.</p>
              </div>
              <div className="row" style={{ flexWrap: 'wrap' }}>
                <select
                  aria-label="Select SQL Report"
                  value={selectedReport}
                  onChange={(e) => setSelectedReport(e.target.value)}
                >
                  <option value="">-- Select a SQL Report to Load --</option>
                  {REPORT_OPTIONS.map((opt) => (
                    <option key={opt.value} value={opt.value}>
                      {opt.label}
                    </option>
                  ))}
                </select>
                {selectedReport && (
                  <button
                    type="button"
                    className="btn small"
                    disabled={reportLoading}
                    onClick={() => fetchSelectedReport(selectedReport, minN, selectedCustomerId)}
                  >
                    {reportLoading ? 'Loading...' : 'Reload Report'}
                  </button>
                )}
              </div>
            </div>
          </div>

          {!selectedReport && (
            <div className="report-empty-state">
              Select any of the 5 reports above to query and display paginated results without overloading the database.
            </div>
          )}

          {selectedReport === 'top-accounts' && (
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
                    {reportLoading ? (
                      <tr><td colSpan="5" className="muted">Loading report...</td></tr>
                    ) : topAccounts.length === 0 ? (
                      <tr><td colSpan="5" className="muted">No transaction volume data yet.</td></tr>
                    ) : (
                      topAccountsPaged.pageItems.map((r, i) => (
                        <tr key={i}>
                          <td>{topAccountsPaged.startIdx + i + 1}</td>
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
              <Pagination
                totalItems={topAccounts.length}
                currentPage={reportPage}
                pageSize={reportPageSize}
                onPageChange={setReportPage}
                onPageSizeChange={setReportPageSize}
              />
            </div>
          )}

          {selectedReport === 'failed-by-reason' && (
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
                    {reportLoading ? (
                      <tr><td colSpan="4" className="muted">Loading report...</td></tr>
                    ) : failedByReason.length === 0 ? (
                      <tr><td colSpan="4" className="muted">No failed transactions recorded.</td></tr>
                    ) : (
                      failedByReasonPaged.pageItems.map((r, i) => (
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
              <Pagination
                totalItems={failedByReason.length}
                currentPage={reportPage}
                pageSize={reportPageSize}
                onPageChange={setReportPage}
                onPageSizeChange={setReportPageSize}
              />
            </div>
          )}

          {selectedReport === 'daily-volume' && (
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
                    {reportLoading ? (
                      <tr><td colSpan="5" className="muted">Loading report...</td></tr>
                    ) : dailyVolume.length === 0 ? (
                      <tr><td colSpan="5" className="muted">No daily volume data yet.</td></tr>
                    ) : (
                      dailyVolumePaged.pageItems.map((r, i) => (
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
              <Pagination
                totalItems={dailyVolume.length}
                currentPage={reportPage}
                pageSize={reportPageSize}
                onPageChange={setReportPage}
                onPageSizeChange={setReportPageSize}
              />
            </div>
          )}

          {selectedReport === 'active-accounts' && (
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
                  <button
                    type="button"
                    className="btn small primary"
                    onClick={() => {
                      setReportPage(1);
                      fetchSelectedReport('active-accounts', minN, selectedCustomerId);
                    }}
                  >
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
                    {reportLoading ? (
                      <tr><td colSpan="5" className="muted">Loading report...</td></tr>
                    ) : activeAccounts.length === 0 ? (
                      <tr><td colSpan="5" className="muted">No accounts found with &gt; {minN} transactions.</td></tr>
                    ) : (
                      activeAccountsPaged.pageItems.map((r, i) => (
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
              <Pagination
                totalItems={activeAccounts.length}
                currentPage={reportPage}
                pageSize={reportPageSize}
                onPageChange={setReportPage}
                onPageSizeChange={setReportPageSize}
              />
            </div>
          )}

          {selectedReport === 'customer-history' && (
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
                    {reportLoading ? (
                      <tr><td colSpan="8" className="muted">Loading report...</td></tr>
                    ) : customerHistory.length === 0 ? (
                      <tr><td colSpan="8" className="muted">No transactions for selected customer.</td></tr>
                    ) : (
                      customerHistoryPaged.pageItems.map((row, i) => (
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
              <Pagination
                totalItems={customerHistory.length}
                currentPage={reportPage}
                pageSize={reportPageSize}
                onPageChange={setReportPage}
                onPageSizeChange={setReportPageSize}
              />
            </div>
          )}
        </div>
      )}

      {/* ADMIN TAB 2: 5 MANDATORY TEST CASES + SEQUENCE DIAGRAMS */}
      {adminTab === 'tests' && (
        <div className="page-stack">
          <div className="card">
            <div className="card-top">
              <div>
                <h3>5 Mandatory Live Test Cases</h3>
                <p className="muted">Click any test row or "View Diagram" to inspect its step-by-step concurrency &amp; database flow</p>
              </div>
              <button type="button" className="btn primary" disabled={runningAll} onClick={runAllTests}>
                {runningAll ? 'Running...' : 'Run All 5 Tests'}
              </button>
            </div>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr><th>Test Case</th><th>Status</th><th>Result Details</th><th>Actions</th></tr>
                </thead>
                <tbody>
                  {testCases.map((tc) => {
                    const res = testResults[tc.id];
                    const tagClass = res?.status === 'PASS' ? 'ok' : res?.status === 'FAIL' ? 'err' : 'warn';
                    const isSelected = selectedDiagramId === tc.id;
                    return (
                      <tr key={tc.id} className={isSelected ? 'selected-row' : ''}>
                        <td><strong>{tc.title}</strong></td>
                        <td>{res ? <span className={`tag ${tagClass}`}>{res.status}</span> : <span className="muted">Not run</span>}</td>
                        <td className="mono">{res?.detail || '-'}</td>
                        <td>
                          <div className="row">
                            <button
                              type="button"
                              className="btn small primary"
                              onClick={() => {
                                setSelectedDiagramId(tc.id);
                                tc.fn();
                              }}
                            >
                              Run
                            </button>
                            <button
                              type="button"
                              className="btn small"
                              onClick={() => setSelectedDiagramId(tc.id)}
                            >
                              {isSelected ? 'Viewing Diagram' : 'View Diagram'}
                            </button>
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>

          {TEST_DIAGRAMS[selectedDiagramId] && (
            <div className="card report-card">
              <div className="card-top">
                <div>
                  <h3>Architecture &amp; Sequence Diagram — {testCases.find((t) => t.id === selectedDiagramId)?.title}</h3>
                  <p className="muted">{TEST_DIAGRAMS[selectedDiagramId].summary}</p>
                </div>
                <div className="tabs">
                  {testCases.map((tc) => (
                    <button
                      key={tc.id}
                      type="button"
                      className={`tab ${selectedDiagramId === tc.id ? 'active' : ''}`}
                      onClick={() => setSelectedDiagramId(tc.id)}
                    >
                      Test #{tc.id}
                    </button>
                  ))}
                </div>
              </div>

              <div className="diagram-legend">
                <span><i className="legend-dot ok" /> Committed / Acquired</span>
                <span><i className="legend-dot wait" /> Waiting on Row Lock</span>
                <span><i className="legend-dot err" /> Rejected / Rolled Back</span>
                <span><i className="legend-dot info" /> System Invariant</span>
              </div>

              <SequenceDiagram
                title={testCases.find((t) => t.id === selectedDiagramId)?.title}
                actors={TEST_DIAGRAMS[selectedDiagramId].actors}
                steps={TEST_DIAGRAMS[selectedDiagramId].steps}
              />

              <div className="expected-banner">
                <strong>Expected Guarantee:</strong> {TEST_DIAGRAMS[selectedDiagramId].expected}
              </div>
            </div>
          )}
        </div>
      )}

      {/* ADMIN TAB 3: MANAGE CUSTOMERS & ACCOUNTS */}
      {adminTab === 'manage' && (
        <AccountsPage
          customers={customers}
          accounts={accounts}
          onRefresh={onRefresh}
          notify={notify}
        />
      )}

      {/* ADMIN TAB 4: ALL TRANSACTIONS & AUDIT */}
      {adminTab === 'audit' && (
        <div className="page-stack">
          <div className="card">
            <h3>All Ledger Transactions ({transactions.length})</h3>
            <div className="table-wrap">
              <table>
                <thead><tr><th>Tx ID</th><th>Type</th><th>From → To</th><th>Amount</th><th>Status</th><th>Time</th></tr></thead>
                <tbody>
                  {transactions.length === 0 ? (
                    <tr><td colSpan="6" className="muted">No transactions</td></tr>
                  ) : (
                    txPaged.pageItems.map((t) => (
                      <tr key={t.id}>
                        <td className="mono">{t.transactionId}</td>
                        <td>{t.type}</td>
                        <td className="mono">{t.sourceAccount?.accountNumber || '-'} → {t.destinationAccount?.accountNumber || '-'}</td>
                        <td><strong>{formatMoney(t.amount)}</strong></td>
                        <td><span className="tag ok">{t.status}</span></td>
                        <td className="mono">{formatTime(t.createdAt)}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
            <Pagination
              totalItems={transactions.length}
              currentPage={txPage}
              pageSize={txPageSize}
              onPageChange={setTxPage}
              onPageSizeChange={setTxPageSize}
            />
          </div>

          <div className="grid-2">
            <div className="card">
              <h3>Audit Trail ({audits.length})</h3>
              <div className="table-wrap">
                <table>
                  <thead><tr><th>Action</th><th>Status</th><th>Reason</th><th>Time</th></tr></thead>
                  <tbody>
                    {audits.length === 0 ? (
                      <tr><td colSpan="4" className="muted">No audits</td></tr>
                    ) : (
                      auditPaged.pageItems.map((a) => (
                        <tr key={a.id}>
                          <td>{a.action}</td>
                          <td><span className={`tag ${a.status === 'SUCCESS' ? 'ok' : 'err'}`}>{a.status}</span></td>
                          <td>{a.reason}</td>
                          <td className="mono">{formatTime(a.timestamp)}</td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
              <Pagination
                totalItems={audits.length}
                currentPage={auditPage}
                pageSize={auditPageSize}
                onPageChange={setAuditPage}
                onPageSizeChange={setAuditPageSize}
              />
            </div>

            <div className="card">
              <h3>Failed Transactions ({failedTransactions.length})</h3>
              <div className="table-wrap">
                <table>
                  <thead><tr><th>Action</th><th>Category</th><th>Reason</th><th>Time</th></tr></thead>
                  <tbody>
                    {failedTransactions.length === 0 ? (
                      <tr><td colSpan="4" className="muted">No failures</td></tr>
                    ) : (
                      failedPaged.pageItems.map((f) => (
                        <tr key={f.id}>
                          <td>{f.action}</td>
                          <td><span className="tag err">{f.errorCategory}</span></td>
                          <td>{f.reason}</td>
                          <td className="mono">{formatTime(f.createdAt)}</td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
              <Pagination
                totalItems={failedTransactions.length}
                currentPage={failPage}
                pageSize={failPageSize}
                onPageChange={setFailPage}
                onPageSizeChange={setFailPageSize}
              />
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
