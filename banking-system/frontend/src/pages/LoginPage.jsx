import { useState } from 'react';
import { apiRequest } from '../api';

export default function LoginPage({ customers, onLoginCustomer, onLoginAdmin, onRefresh, notify }) {
  const [email, setEmail] = useState('');
  const [isRegistering, setIsRegistering] = useState(false);
  const [regName, setRegName] = useState('');
  const [regEmail, setRegEmail] = useState('');

  async function handleCustomerLogin(e) {
    e.preventDefault();
    const target = email.trim().toLowerCase();
    if (!target) return;

    const latestCustomers = await apiRequest('/api/customers');
    const found = (latestCustomers || []).find(
      (c) => (c.email || '').toLowerCase() === target
    );

    if (!found) {
      notify('No customer found with this email. Please register first.', 'error');
      return;
    }

    onLoginCustomer(found);
    notify(`Welcome, ${found.name}!`, 'success');
  }

  async function handleRegister(e) {
    e.preventDefault();
    try {
      const created = await apiRequest('/api/customers', {
        method: 'POST',
        body: JSON.stringify({
          name: regName.trim(),
          email: regEmail.trim(),
        }),
      });
      await onRefresh();
      onLoginCustomer(created);
      notify(`Registered & logged in as ${created.name}`, 'success');
    } catch (err) {
      notify(err.message, 'error');
    }
  }

  return (
    <div className="login-wrap">
      <div className="login-grid">
        {/* Customer Login / Register */}
        <div className="card">
          <div className="card-top">
            <h2>{isRegistering ? 'New Customer Registration' : 'Customer Login'}</h2>
            <button
              type="button"
              className="btn small"
              onClick={() => setIsRegistering(!isRegistering)}
            >
              {isRegistering ? 'Back to Login' : 'New Customer?'}
            </button>
          </div>

          {!isRegistering ? (
            <form onSubmit={handleCustomerLogin} className="form">
              <label>
                Customer Email
                <input
                  type="email"
                  placeholder="Enter your email (e.g. aarav@example.com)"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  required
                />
              </label>

              {customers.length > 0 && (
                <label>
                  Or Quick Select Existing Customer
                  <select
                    value=""
                    onChange={(e) => {
                      if (e.target.value) setEmail(e.target.value);
                    }}
                  >
                    <option value="">-- Choose customer to fill email --</option>
                    {customers.map((c) => (
                      <option key={c.id} value={c.email}>
                        {c.name} ({c.email})
                      </option>
                    ))}
                  </select>
                </label>
              )}

              <button type="submit" className="btn primary">
                Login as Customer
              </button>
            </form>
          ) : (
            <form onSubmit={handleRegister} className="form">
              <label>
                Full Name
                <input
                  type="text"
                  placeholder="Rahul Sharma"
                  value={regName}
                  onChange={(e) => setRegName(e.target.value)}
                  required
                />
              </label>
              <label>
                Email
                <input
                  type="email"
                  placeholder="rahul@example.com"
                  value={regEmail}
                  onChange={(e) => setRegEmail(e.target.value)}
                  required
                />
              </label>
              <button type="submit" className="btn success">
                Create Profile &amp; Login
              </button>
            </form>
          )}
        </div>

        {/* Admin Login */}
        <div className="card admin-box">
          <h2>Admin Portal</h2>
          <p className="muted">
            Access full bank overview, 5 SQL volume reports, 5 mandatory concurrency/reliability test cases, customer/account management, and audit logs.
          </p>
          <div className="admin-list">
            <div>• 5 Volume &amp; Analytics SQL Reports</div>
            <div>• 5 Live Mandatory Test Cases</div>
            <div>• All Customers, Accounts &amp; Status Controls</div>
            <div>• Audit Trail &amp; Failed Transactions</div>
          </div>
          <button
            type="button"
            className="btn warn"
            onClick={() => {
              onLoginAdmin();
              notify('Logged in to Admin Portal', 'success');
            }}
          >
            Enter Admin Dashboard
          </button>
        </div>
      </div>
    </div>
  );
}
