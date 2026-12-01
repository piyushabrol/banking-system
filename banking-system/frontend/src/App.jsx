import { useEffect, useState } from 'react';
import { apiRequest } from './api';
import LoginPage from './pages/LoginPage';
import CustomerPortal from './pages/CustomerPortal';
import AdminPortal from './pages/AdminPortal';

const SESSION_KEY = 'banking_ui_session';

export default function App() {
  const [session, setSession] = useState(() => {
    try {
      const saved = sessionStorage.getItem(SESSION_KEY);
      return saved ? JSON.parse(saved) : null;
    } catch {
      return null;
    }
  });

  const [customers, setCustomers] = useState([]);
  const [accounts, setAccounts] = useState([]);
  const [transactions, setTransactions] = useState([]);
  const [audits, setAudits] = useState([]);
  const [failedTransactions, setFailedTransactions] = useState([]);
  const [banner, setBanner] = useState(null);

  function notify(text, type = 'success') {
    setBanner({ text, type });
    setTimeout(() => {
      setBanner((current) => (current?.text === text ? null : current));
    }, 3000);
  }

  function saveSession(next) {
    setSession(next);
    if (next) {
      sessionStorage.setItem(SESSION_KEY, JSON.stringify(next));
    } else {
      sessionStorage.removeItem(SESSION_KEY);
    }
  }

  async function loadAllData() {
    try {
      const [cust, acc, tx, aud, failed] = await Promise.all([
        apiRequest('/api/customers'),
        apiRequest('/api/accounts'),
        apiRequest('/api/transactions'),
        apiRequest('/api/audit'),
        apiRequest('/api/failed-transactions'),
      ]);
      setCustomers(cust || []);
      setAccounts(acc || []);
      setTransactions((tx || []).slice().sort((a, b) => (b.id || 0) - (a.id || 0)));
      setAudits(aud || []);
      setFailedTransactions(failed || []);
    } catch (err) {
      notify('Could not connect to backend API: ' + err.message, 'error');
    }
  }

  useEffect(() => {
    loadAllData();
  }, []);

  const activeCustomer =
    session?.role === 'CUSTOMER'
      ? customers.find((c) => c.id === session.customer?.id) || session.customer
      : null;

  return (
    <div className="container">
      <header className="header card header-card">
        <div className="brand-row">
          <div className="logo-badge">CB</div>
          <div>
            <h1>CoreBank Transaction System</h1>
            <p className="muted">
              {session?.role === 'ADMIN' && 'Admin Dashboard — Reports, Tests & Bank Oversight'}
              {session?.role === 'CUSTOMER' && `${activeCustomer?.name} (${activeCustomer?.email})`}
              {!session && 'Sign in as Customer or open the Admin Portal'}
            </p>
          </div>
        </div>

        <div className="row">
          {session && (
            <span className={`tag ${session.role === 'ADMIN' ? 'warn' : 'ok'}`}>
              {session.role}
            </span>
          )}
          {session && (
            <button
              type="button"
              className="btn danger-outline"
              onClick={() => saveSession(null)}
            >
              Logout / Switch Role
            </button>
          )}
        </div>
      </header>

      {banner && (
        <div className={`banner ${banner.type}`}>
          {banner.text}
        </div>
      )}

      {!session && (
        <LoginPage
          customers={customers}
          onLoginCustomer={(customer) => saveSession({ role: 'CUSTOMER', customer })}
          onLoginAdmin={() => saveSession({ role: 'ADMIN' })}
          onRefresh={loadAllData}
          notify={notify}
        />
      )}

      {session?.role === 'CUSTOMER' && activeCustomer && (
        <CustomerPortal
          customer={activeCustomer}
          accounts={accounts}
          onRefresh={loadAllData}
          notify={notify}
        />
      )}

      {session?.role === 'ADMIN' && (
        <AdminPortal
          customers={customers}
          accounts={accounts}
          transactions={transactions}
          audits={audits}
          failedTransactions={failedTransactions}
          onRefresh={loadAllData}
          notify={notify}
        />
      )}
    </div>
  );
}
