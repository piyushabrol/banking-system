import { useEffect, useState } from 'react';
import { apiRequest, getSession, storeSession } from './api';
import LoginPage from './pages/LoginPage';
import CustomerPortal from './pages/CustomerPortal';
import AdminPortal from './pages/AdminPortal';

export default function App() {
  const [session, setSession] = useState(() => getSession());

  const [customers, setCustomers] = useState([]);
  const [accounts, setAccounts] = useState([]);
  const [recipients, setRecipients] = useState([]);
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
    storeSession(next);
    setSession(next);
  }

  function logout() {
    saveSession(null);
    setCustomers([]);
    setAccounts([]);
    setRecipients([]);
    setTransactions([]);
    setAudits([]);
    setFailedTransactions([]);
  }

  async function loadAllData() {
    const current = getSession();
    if (!current) return;

    try {
      if (current.role === 'ADMIN') {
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
      } else {
        const [mine, recips] = await Promise.all([
          apiRequest('/api/accounts/my'),
          apiRequest('/api/accounts/recipients'),
        ]);
        setAccounts(mine || []);
        setRecipients(recips || []);
      }
    } catch (err) {
      if (err.status !== 401) {
        notify('Could not load data: ' + err.message, 'error');
      }
    }
  }

  // Token expired / rejected by the API -> back to the login screen
  useEffect(() => {
    function handleExpired() {
      setSession(null);
      notify('Session expired. Please login again.', 'error');
    }
    window.addEventListener('auth-expired', handleExpired);
    return () => window.removeEventListener('auth-expired', handleExpired);
  }, []);

  // Load data whenever a (new) session becomes active
  useEffect(() => {
    if (session?.token) {
      loadAllData();
    }
  }, [session?.token]);

  return (
    <div className="app-wrapper">
      <div className="container main-content">
        <header className="header card header-card">
          <div className="brand-row">
            <div className="logo-badge">CB</div>
            <div>
              <h1>CoreBank Transaction System</h1>
              <p className="muted">
                {session?.role === 'ADMIN' && 'Admin Dashboard — Reports, Tests & Bank Oversight'}
                {session?.role === 'CUSTOMER' && `${session.customer?.name} (${session.customer?.email})`}
                {!session && 'Sign in with your email and password'}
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
              <button type="button" className="btn danger-outline" onClick={logout}>
                Logout
              </button>
            )}
          </div>
        </header>

        {banner && (
          <div className={`banner ${banner.type}`}>
            {banner.text}
          </div>
        )}

        {!session && <LoginPage onLogin={saveSession} notify={notify} />}

        {session?.role === 'CUSTOMER' && session.customer && (
          <CustomerPortal
            customer={session.customer}
            accounts={accounts}
            recipients={recipients}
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

      <footer className="app-footer">
        <div className="container footer-inner">
          <div className="footer-left">
            <strong>CoreBank Transaction Processing System</strong>
            <span className="muted">
              Java 17 • Spring Boot • MySQL 8 • JWT Auth • Pessimistic Locking • Idempotency • Audit Trail
            </span>
          </div>
          <div className="footer-right">
            <span className="powered-badge">Powered by Newgen</span>
          </div>
        </div>
      </footer>
    </div>
  );
}
