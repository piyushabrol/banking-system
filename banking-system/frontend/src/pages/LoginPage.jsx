import { useState } from 'react';
import { apiRequest } from '../api';

export default function LoginPage({ onLogin, notify }) {
  const [mode, setMode] = useState('customer'); // customer | register | admin
  const [busy, setBusy] = useState(false);

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');

  const [regName, setRegName] = useState('');
  const [regEmail, setRegEmail] = useState('');
  const [regPassword, setRegPassword] = useState('');

  const [adminEmail, setAdminEmail] = useState('');
  const [adminPassword, setAdminPassword] = useState('');

  async function submit(path, payload, successMessage) {
    setBusy(true);
    try {
      const res = await apiRequest(path, {
        method: 'POST',
        body: JSON.stringify(payload),
      });
      onLogin({ token: res.token, role: res.role, customer: res.customer || null });
      notify(successMessage(res), 'success');
    } catch (err) {
      notify(err.message, 'error');
    } finally {
      setBusy(false);
    }
  }

  function handleCustomerLogin(e) {
    e.preventDefault();
    submit('/api/auth/login', { email: email.trim(), password },
      (res) => `Welcome back, ${res.customer.name}!`);
  }

  function handleRegister(e) {
    e.preventDefault();
    submit('/api/auth/register',
      { name: regName.trim(), email: regEmail.trim(), password: regPassword },
      (res) => `Account created. Welcome, ${res.customer.name}!`);
  }

  function handleAdminLogin(e) {
    e.preventDefault();
    submit('/api/auth/admin/login',
      { email: adminEmail.trim(), password: adminPassword },
      () => 'Logged in as Admin');
  }

  return (
    <div className="login-wrap">
      <div className="login-card card">
        <div className="login-tabs tabs">
          <button
            type="button"
            className={`tab ${mode === 'customer' ? 'active' : ''}`}
            onClick={() => setMode('customer')}
          >
            Customer Login
          </button>
          <button
            type="button"
            className={`tab ${mode === 'register' ? 'active' : ''}`}
            onClick={() => setMode('register')}
          >
            New Customer
          </button>
          <button
            type="button"
            className={`tab ${mode === 'admin' ? 'active' : ''}`}
            onClick={() => setMode('admin')}
          >
            Admin Login
          </button>
        </div>

        {mode === 'customer' && (
          <form onSubmit={handleCustomerLogin} className="form">
            <h2>Sign in to your account</h2>
            <label>
              Email
              <input
                type="email"
                autoComplete="username"
                placeholder="you@example.com"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
              />
            </label>
            <label>
              Password
              <input
                type="password"
                autoComplete="current-password"
                placeholder="Your password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
              />
            </label>
            <button type="submit" className="btn primary" disabled={busy}>
              {busy ? 'Signing in...' : 'Login'}
            </button>
            <p className="muted">
              First time? Use <strong>New Customer</strong>. Existing customer without a password? Ask the admin to set one.
            </p>
          </form>
        )}

        {mode === 'register' && (
          <form onSubmit={handleRegister} className="form">
            <h2>Create your customer profile</h2>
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
                autoComplete="username"
                placeholder="rahul@example.com"
                value={regEmail}
                onChange={(e) => setRegEmail(e.target.value)}
                required
              />
            </label>
            <label>
              Password (min 6 characters)
              <input
                type="password"
                autoComplete="new-password"
                minLength={6}
                placeholder="Choose a password"
                value={regPassword}
                onChange={(e) => setRegPassword(e.target.value)}
                required
              />
            </label>
            <button type="submit" className="btn success" disabled={busy}>
              {busy ? 'Creating...' : 'Create Profile & Login'}
            </button>
          </form>
        )}

        {mode === 'admin' && (
          <form onSubmit={handleAdminLogin} className="form">
            <h2>Admin Console</h2>
            <label>
              Admin Email
              <input
                type="email"
                autoComplete="username"
                placeholder="admin email"
                value={adminEmail}
                onChange={(e) => setAdminEmail(e.target.value)}
                required
              />
            </label>
            <label>
              Admin Password
              <input
                type="password"
                autoComplete="current-password"
                placeholder="admin password"
                value={adminPassword}
                onChange={(e) => setAdminPassword(e.target.value)}
                required
              />
            </label>
            <button type="submit" className="btn warn" disabled={busy}>
              {busy ? 'Signing in...' : 'Login as Admin'}
            </button>
            <p className="muted">
              Admin credentials are configured on the server (<code>app.admin.email</code> / <code>app.admin.password</code>).
            </p>
          </form>
        )}
      </div>
    </div>
  );
}
