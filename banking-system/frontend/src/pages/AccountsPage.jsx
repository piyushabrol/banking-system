import { useState } from 'react';
import { apiRequest, formatMoney } from '../api';
import Pagination, { paginate } from '../components/Pagination';

function generateAccountNumber() {
  return 'ACC' + Math.floor(10000 + Math.random() * 89999);
}

export default function AccountsPage({ customers, accounts, onRefresh, notify }) {
  const [custName, setCustName] = useState('');
  const [custEmail, setCustEmail] = useState('');
  const [custPassword, setCustPassword] = useState('');

  const [customerId, setCustomerId] = useState('');
  const [balance, setBalance] = useState('10000');
  const [status, setStatus] = useState('ACTIVE');
  const [lastCreatedAccount, setLastCreatedAccount] = useState(null);

  const [custPage, setCustPage] = useState(1);
  const [custPageSize, setCustPageSize] = useState(10);
  const [accPage, setAccPage] = useState(1);
  const [accPageSize, setAccPageSize] = useState(10);

  async function handleCreateCustomer(e) {
    e.preventDefault();
    try {
      // Public registration endpoint hashes the password (BCrypt); returned token is ignored here
      const created = await apiRequest('/api/auth/register', {
        method: 'POST',
        body: JSON.stringify({
          name: custName.trim(),
          email: custEmail.trim(),
          password: custPassword,
        }),
      });
      setCustName('');
      setCustEmail('');
      setCustPassword('');
      setCustomerId(String(created.customer.id));
      notify(`Customer created: ${created.customer.name} (ID ${created.customer.id})`, 'success');
      await onRefresh();
    } catch (err) {
      notify(err.message, 'error');
    }
  }

  async function handleSetPassword(customer) {
    const newPassword = window.prompt(`Set a new password for ${customer.name} (min 6 characters):`);
    if (newPassword === null) return;
    try {
      await apiRequest(`/api/auth/admin/customers/${customer.id}/password`, {
        method: 'POST',
        body: JSON.stringify({ password: newPassword }),
      });
      notify(`Password updated for ${customer.email}`, 'success');
    } catch (err) {
      notify(err.message, 'error');
    }
  }

  async function handleCreateAccount(e) {
    e.preventDefault();
    const selectedCustomerId = customerId || (customers[0]?.id ? String(customers[0].id) : '');
    if (!selectedCustomerId) {
      notify('Please create a customer first.', 'error');
      return;
    }

    const generatedAccNo = generateAccountNumber();
    try {
      const created = await apiRequest('/api/accounts', {
        method: 'POST',
        body: JSON.stringify({
          accountNumber: generatedAccNo,
          balance: Number(balance),
          status,
          customer: { id: Number(selectedCustomerId) },
        }),
      });
      const finalAccNo = created.accountNumber || generatedAccNo;
      setLastCreatedAccount({
        accountNumber: finalAccNo,
        balance: created.balance ?? Number(balance),
      });
      notify(`Account ${finalAccNo} created successfully.`, 'success');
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
      notify(`${acc.accountNumber} is now ${nextStatus}`, 'success');
      await onRefresh();
    } catch (err) {
      notify(err.message, 'error');
    }
  }

  const custPaged = paginate(customers, custPage, custPageSize);
  const accPaged = paginate(accounts, accPage, accPageSize);

  return (
    <div className="page-stack">
      <div className="grid-2">
        <div className="card">
          <h3>Create Customer</h3>
          <form onSubmit={handleCreateCustomer} className="form">
            <label>
              Name
              <input
                type="text"
                placeholder="Rahul Sharma"
                value={custName}
                onChange={(e) => setCustName(e.target.value)}
                required
              />
            </label>
            <label>
              Email
              <input
                type="email"
                placeholder="rahul@example.com"
                value={custEmail}
                onChange={(e) => setCustEmail(e.target.value)}
                required
              />
            </label>
            <label>
              Password (min 6 characters)
              <input
                type="password"
                autoComplete="new-password"
                minLength={6}
                placeholder="Login password for the customer"
                value={custPassword}
                onChange={(e) => setCustPassword(e.target.value)}
                required
              />
            </label>
            <button type="submit" className="btn primary">Create Customer</button>
          </form>
        </div>

        <div className="card">
          <h3>Create Account</h3>
          <p className="muted">Account Number is generated automatically after you click Create Account.</p>
          <form onSubmit={handleCreateAccount} className="form">
            <label>
              Customer
              <select
                value={customerId || (customers[0]?.id ?? '')}
                onChange={(e) => setCustomerId(e.target.value)}
                required
              >
                {customers.length === 0 && <option value="">No customers yet</option>}
                {customers.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name} ({c.email})
                  </option>
                ))}
              </select>
            </label>
            <div className="grid-2">
              <label>
                Initial Balance (₹)
                <input
                  type="number"
                  step="0.01"
                  min="0"
                  value={balance}
                  onChange={(e) => setBalance(e.target.value)}
                  required
                />
              </label>
              <label>
                Status
                <select value={status} onChange={(e) => setStatus(e.target.value)}>
                  <option value="ACTIVE">ACTIVE</option>
                  <option value="INACTIVE">INACTIVE</option>
                </select>
              </label>
            </div>
            <button type="submit" className="btn primary">Create Account</button>
          </form>

          {lastCreatedAccount && (
            <div className="created-account-banner">
              <span>
                <strong>Account Created!</strong> Account No:{' '}
                <span className="mono"><strong>{lastCreatedAccount.accountNumber}</strong></span>
              </span>
              <span>Balance: <strong>{formatMoney(lastCreatedAccount.balance)}</strong></span>
            </div>
          )}
        </div>
      </div>

      <div className="card">
        <h3>Customers ({customers.length})</h3>
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>ID</th>
                <th>Name</th>
                <th>Email</th>
                <th>Login Password</th>
              </tr>
            </thead>
            <tbody>
              {customers.length === 0 ? (
                <tr><td colSpan="4" className="muted">No customers found.</td></tr>
              ) : (
                custPaged.pageItems.map((c) => (
                  <tr key={c.id}>
                    <td>{c.id}</td>
                    <td>{c.name}</td>
                    <td>{c.email}</td>
                    <td>
                      <button type="button" className="btn small" onClick={() => handleSetPassword(c)}>
                        Set / Reset Password
                      </button>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
        <Pagination
          totalItems={customers.length}
          currentPage={custPage}
          pageSize={custPageSize}
          onPageChange={setCustPage}
          onPageSizeChange={setCustPageSize}
        />
      </div>

      <div className="card">
        <h3>Accounts ({accounts.length})</h3>
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Account No</th>
                <th>Customer</th>
                <th>Balance</th>
                <th>Status</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {accounts.length === 0 ? (
                <tr><td colSpan="5" className="muted">No accounts found.</td></tr>
              ) : (
                accPaged.pageItems.map((a) => (
                  <tr key={a.id}>
                    <td className="mono">{a.accountNumber}</td>
                    <td>{a.customer?.name || `Customer #${a.customer?.id ?? '-'}`}</td>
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
          totalItems={accounts.length}
          currentPage={accPage}
          pageSize={accPageSize}
          onPageChange={setAccPage}
          onPageSizeChange={setAccPageSize}
        />
      </div>
    </div>
  );
}
