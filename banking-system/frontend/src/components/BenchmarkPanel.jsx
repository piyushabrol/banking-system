import { useEffect, useState } from 'react';
import { apiRequest } from '../api';

function VerticalBarChart({ title, subtitle, data, valueKey, unit, barColor, showLine = false }) {
  if (!data || data.length === 0) return null;

  const width = 520;
  const height = 250;
  const padLeft = 56;
  const padRight = 24;
  const padTop = 32;
  const padBottom = 46;
  const plotW = width - padLeft - padRight;
  const plotH = height - padTop - padBottom;

  const maxVal = Math.max(...data.map((d) => Number(d[valueKey] || 0)), 1);
  const slotW = plotW / data.length;
  const barW = Math.min(64, slotW * 0.52);

  const points = data.map((d, i) => {
    const val = Number(d[valueKey] || 0);
    const cx = padLeft + slotW * i + slotW / 2;
    const h = (val / maxVal) * plotH;
    const y = padTop + plotH - h;
    return { ...d, val, cx, y, h };
  });

  const polyline = points.map((p) => `${p.cx},${p.y}`).join(' ');

  return (
    <div className="card chart-card">
      <h4>{title}</h4>
      <p className="muted">{subtitle}</p>
      <svg viewBox={`0 0 ${width} ${height}`} className="bench-svg" role="img" aria-label={title}>
        {/* Grid lines */}
        {[0, 0.25, 0.5, 0.75, 1].map((t, idx) => {
          const gy = padTop + plotH - t * plotH;
          const labelVal = Math.round(maxVal * t);
          return (
            <g key={idx}>
              <line x1={padLeft} y1={gy} x2={width - padRight} y2={gy} stroke="#e2e8f0" strokeWidth="1" />
              <text x={padLeft - 8} y={gy + 4} textAnchor="end" fontSize="10.5" fill="#64748b">
                {labelVal}
              </text>
            </g>
          );
        })}

        {/* Bars */}
        {points.map((p, i) => (
          <g key={i}>
            <rect
              x={p.cx - barW / 2}
              y={p.y}
              width={barW}
              height={Math.max(2, p.h)}
              rx="6"
              fill={barColor}
              opacity="0.88"
            />
            <text x={p.cx} y={p.y - 8} textAnchor="middle" fontSize="11.5" fontWeight="700" fill="#0f172a">
              {p.val.toLocaleString('en-IN')}{unit ? ` ${unit}` : ''}
            </text>
            <text x={p.cx} y={padTop + plotH + 20} textAnchor="middle" fontSize="12" fontWeight="700" fill="#1e293b">
              {p.workers} {p.workers === 1 ? 'Worker' : 'Workers'}
            </text>
          </g>
        ))}

        {/* Optional trend curve */}
        {showLine && points.length > 1 && (
          <>
            <polyline fill="none" stroke="#0f172a" strokeWidth="2" strokeDasharray="4 3" points={polyline} />
            {points.map((p, i) => (
              <circle key={i} cx={p.cx} cy={p.y} r="4" fill="#0f172a" />
            ))}
          </>
        )}
      </svg>
    </div>
  );
}

export default function BenchmarkPanel({ onRefresh, notify }) {
  const [txCount, setTxCount] = useState(50000);
  const [workerMode, setWorkerMode] = useState('ALL');
  const [autoCleanup, setAutoCleanup] = useState(true);
  const [snapshot, setSnapshot] = useState(null);
  const [starting, setStarting] = useState(false);
  const [cleaning, setCleaning] = useState(false);

  async function fetchStatus() {
    try {
      const data = await apiRequest('/api/reports/benchmark/status');
      setSnapshot(data);
      return data;
    } catch {
      return null;
    }
  }

  useEffect(() => {
    fetchStatus();
  }, []);

  useEffect(() => {
    if (snapshot?.state !== 'RUNNING') return undefined;

    const timer = setInterval(async () => {
      const latest = await fetchStatus();
      if (latest && latest.state !== 'RUNNING') {
        clearInterval(timer);
        if (onRefresh) onRefresh();
        if (latest.state === 'COMPLETED') {
          notify('Benchmark completed across all worker configurations!', 'success');
        }
      }
    }, 1000);

    return () => clearInterval(timer);
  }, [snapshot?.state]);

  async function handleStart() {
    setStarting(true);
    const workers = workerMode === 'ALL' ? [1, 5, 10, 20] : [Number(workerMode)];
    try {
      const started = await apiRequest('/api/reports/benchmark/start', {
        method: 'POST',
        body: JSON.stringify({
          transactionsPerWorker: Number(txCount),
          workers,
          autoCleanup,
        }),
      });
      setSnapshot(started);
      notify(`Started ${Number(txCount).toLocaleString('en-IN')} transaction benchmark`, 'success');
    } catch (err) {
      notify(err.message, 'error');
    } finally {
      setStarting(false);
    }
  }

  async function handleStop() {
    try {
      const stopped = await apiRequest('/api/reports/benchmark/stop', { method: 'POST' });
      setSnapshot(stopped);
      notify('Stopping benchmark after in-flight transfers finish...', 'error');
    } catch (err) {
      notify(err.message, 'error');
    }
  }

  async function handleCleanup(clearGraphs = false) {
    setCleaning(true);
    try {
      const res = await apiRequest(`/api/reports/benchmark/cleanup?clearGraphs=${clearGraphs}`, {
        method: 'DELETE',
      });
      setSnapshot(res.snapshot);
      if (onRefresh) onRefresh();
      const totalRemoved =
        (res.deletedTransactions || 0) +
        (res.deletedAudits || 0) +
        (res.deletedFailed || 0) +
        (res.deletedAccounts || 0) +
        (res.deletedCustomers || 0);
      notify(
        clearGraphs
          ? `Cleared benchmark graphs and removed ${totalRemoved.toLocaleString('en-IN')} DB records`
          : `Cleaned ${totalRemoved.toLocaleString('en-IN')} benchmark DB records (graphs preserved)`,
        'success'
      );
    } catch (err) {
      notify(err.message, 'error');
    } finally {
      setCleaning(false);
    }
  }

  const isRunning = snapshot?.state === 'RUNNING';
  const results = snapshot?.results || [];
  const dbBundleCount = snapshot?.benchmarkRecordsInDb || 0;
  const baseTps = results.find((r) => r.workers === 1)?.tps || results[0]?.tps || 0;

  const progressTarget = snapshot?.transactionCountPerWorker || txCount;
  const progressDone = snapshot?.completedInCurrentRun || 0;
  const progressPct = Math.min(100, Math.round((progressDone / Math.max(1, progressTarget)) * 100));

  const chartData = results.map((r) => ({
    ...r,
    timeSec: Number((r.executionTimeMs / 1000).toFixed(2)),
  }));

  return (
    <div className="page-stack">
      {/* Control Card */}
      <div className="card report-card">
        <div className="card-top">
          <div>
            <h3>50,000+ Multi-Worker Performance Benchmark</h3>
            <p className="muted">
              Executes real ACID transfers via <code>TransactionService.transferMoney()</code> across 100 accounts using Java <code>ExecutorService</code> &amp; <code>CountDownLatch</code>
            </p>
          </div>
          {snapshot?.state && (
            <span className={`tag ${isRunning ? 'warn' : snapshot.state === 'COMPLETED' ? 'ok' : 'err'}`}>
              {snapshot.state}
            </span>
          )}
        </div>

        <div className="bench-controls">
          <label className="bench-field">
            <span>Transactions per Worker Run</span>
            <select
              value={txCount}
              disabled={isRunning}
              onChange={(e) => setTxCount(Number(e.target.value))}
            >
              <option value={50000}>50,000 Transactions (Mandatory Full Benchmark)</option>
              <option value={10000}>10,000 Transactions (Medium Run)</option>
              <option value={5000}>5,000 Transactions (Fast Comparison)</option>
              <option value={1000}>1,000 Transactions (Quick Live Demo ~5s)</option>
            </select>
          </label>

          <label className="bench-field">
            <span>Worker Configurations</span>
            <select
              value={workerMode}
              disabled={isRunning}
              onChange={(e) => setWorkerMode(e.target.value)}
            >
              <option value="ALL">Compare All: 1, 5, 10, 20 Workers</option>
              <option value="1">1 Worker Only</option>
              <option value="5">5 Workers Only</option>
              <option value="10">10 Workers Only</option>
              <option value="20">20 Workers Only</option>
            </select>
          </label>

          <div className="row" style={{ flexWrap: 'wrap', gap: 8 }}>
            {!isRunning ? (
              <>
                <button
                  type="button"
                  className="btn primary"
                  disabled={starting || cleaning}
                  onClick={handleStart}
                >
                  {starting ? 'Starting...' : `Run ${txCount.toLocaleString('en-IN')} Benchmark`}
                </button>
                <button
                  type="button"
                  className="btn danger-outline"
                  disabled={starting || cleaning}
                  onClick={() => handleCleanup(false)}
                  title="Deletes temporary BMTX_ transactions, audits, and benchmark accounts from MySQL while keeping your graphs"
                >
                  {cleaning
                    ? 'Cleaning...'
                    : dbBundleCount > 0
                      ? `Delete DB Bundle (${dbBundleCount.toLocaleString('en-IN')})`
                      : 'Delete DB Bundle'}
                </button>
                {results.length > 0 && (
                  <button
                    type="button"
                    className="btn ghost"
                    disabled={starting || cleaning}
                    onClick={() => handleCleanup(true)}
                  >
                    Clear Graphs
                  </button>
                )}
              </>
            ) : (
              <button type="button" className="btn danger-outline" onClick={handleStop}>
                Stop Benchmark
              </button>
            )}
          </div>
        </div>

        <label
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: 8,
            marginTop: 10,
            fontSize: 13,
            cursor: isRunning ? 'not-allowed' : 'pointer',
          }}
        >
          <input
            type="checkbox"
            checked={autoCleanup}
            disabled={isRunning}
            onChange={(e) => setAutoCleanup(e.target.checked)}
            style={{ width: 16, height: 16 }}
          />
          <span>
            <strong>Auto-clean temporary DB bundle after benchmark</strong> (deletes dummy{' '}
            <code>BMTX_</code> transactions &amp; <code>BM</code> accounts so reports stay fast, while keeping all graphs)
          </span>
        </label>

        {/* Live Progress Bar */}
        {isRunning && (
          <div className="bench-progress-box">
            <div className="card-top" style={{ marginBottom: 6 }}>
              <strong>
                Active Pool: {snapshot.currentWorkers} Worker{snapshot.currentWorkers > 1 ? 's' : ''} —{' '}
                {progressDone.toLocaleString('en-IN')} / {progressTarget.toLocaleString('en-IN')} txns ({progressPct}%)
              </strong>
              <span className="muted">{snapshot.message}</span>
            </div>
            <div className="progress-track">
              <div className="progress-fill" style={{ width: `${progressPct}%` }} />
            </div>
          </div>
        )}

        {!isRunning && snapshot?.message && (
          <p className="muted" style={{ marginTop: 10 }}>
            {snapshot.message}
          </p>
        )}
      </div>

      {/* Results Table + Graphs */}
      {results.length > 0 && (
        <>
          {/* Worker Comparison Summary Table */}
          <div className="card">
            <h3>Worker-Wise Benchmark Comparison Table</h3>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Workers</th>
                    <th>Total Txns</th>
                    <th>Successful</th>
                    <th>Failed</th>
                    <th>Time (ms)</th>
                    <th>Time (sec)</th>
                    <th>Throughput (TPS)</th>
                    <th>Avg Latency (ms)</th>
                    <th>Speedup</th>
                  </tr>
                </thead>
                <tbody>
                  {results.map((r) => {
                    const speedup = baseTps > 0 ? (r.tps / baseTps).toFixed(2) + 'x' : '-';
                    return (
                      <tr key={r.workers}>
                        <td><strong>{r.workers} {r.workers === 1 ? 'Worker' : 'Workers'}</strong></td>
                        <td className="mono">{r.totalSubmitted.toLocaleString('en-IN')}</td>
                        <td><span className="tag ok">{r.successful.toLocaleString('en-IN')}</span></td>
                        <td>
                          <span className={`tag ${r.failed > 0 ? 'err' : 'ok'}`}>
                            {r.failed.toLocaleString('en-IN')}
                          </span>
                        </td>
                        <td className="mono">{r.executionTimeMs.toLocaleString('en-IN')} ms</td>
                        <td className="mono">{(r.executionTimeMs / 1000).toFixed(2)} s</td>
                        <td><strong className="text-ok">{r.tps.toLocaleString('en-IN')} TPS</strong></td>
                        <td className="mono">{r.avgLatencyMs} ms</td>
                        <td><span className="tag warn">{speedup}</span></td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>

          {/* Side-by-Side Comparison Graphs */}
          <div className="grid-2">
            <VerticalBarChart
              title="Throughput Comparison (TPS by Workers)"
              subtitle="Higher is better — shows concurrency scaling & diminishing returns"
              data={chartData}
              valueKey="tps"
              unit="TPS"
              barColor="#2563eb"
              showLine
            />

            <VerticalBarChart
              title="Total Execution Time (Seconds by Workers)"
              subtitle="Lower is better — total wall-clock time to complete the workload"
              data={chartData}
              valueKey="timeSec"
              unit="s"
              barColor="#059669"
            />
          </div>

          {/* Success vs Failed + Avg Latency Breakdown */}
          <div className="card">
            <h3>Worker-Wise Success Rate &amp; Average Latency Breakdown</h3>
            <div className="split-bars">
              {results.map((r) => {
                const total = Math.max(1, r.totalSubmitted);
                const okPct = ((r.successful / total) * 100).toFixed(2);
                const failPct = ((r.failed / total) * 100).toFixed(2);
                return (
                  <div key={r.workers} className="split-row">
                    <div className="split-head">
                      <strong>{r.workers} {r.workers === 1 ? 'Worker' : 'Workers'}</strong>
                      <span>
                        Success: <strong className="text-ok">{r.successful.toLocaleString('en-IN')} ({okPct}%)</strong>
                        {' • '}
                        Failed: <strong className="text-err">{r.failed.toLocaleString('en-IN')} ({failPct}%)</strong>
                        {' • '}
                        Avg Latency: <strong className="mono">{r.avgLatencyMs} ms</strong>
                      </span>
                    </div>
                    <div className="stacked-track">
                      <div className="stacked-ok" style={{ width: `${okPct}%` }} />
                      <div className="stacked-err" style={{ width: `${failPct}%` }} />
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </>
      )}

      {/* Database Bottleneck & Diminishing Returns Analysis */}
      <div className="card">
        <h3>Why Throughput Stops Scaling Linearly at Higher Thread Counts (Bottleneck Analysis)</h3>
        <div className="grid-2">
          <div className="bottleneck-item">
            <strong>1. HikariCP Connection Pool Ceiling (10 Connections)</strong>
            <p className="muted">
              Spring Boot HikariCP defaults to <code>maximum-pool-size = 10</code>. With 20 worker threads, 10 threads actively hold JDBC connections while the remaining 10 queue waiting for a free connection.
            </p>
          </div>
          <div className="bottleneck-item">
            <strong>2. Pessimistic Row-Lock Contention (<code>FOR UPDATE</code>)</strong>
            <p className="muted">
              Each transfer locks 2 account rows in sorted order. As worker threads rise from 5 → 20 across 100 accounts, probability of two threads targeting an overlapping hot account increases.
            </p>
          </div>
          <div className="bottleneck-item">
            <strong>3. Atomic Commit &amp; Disk Flush (InnoDB Redo Log)</strong>
            <p className="muted">
              Every transfer performs 2 <code>SELECT FOR UPDATE</code>, 1 idempotency <code>SELECT</code>, 2 <code>UPDATE account</code>, 1 <code>INSERT transactions</code>, and 1 <code>INSERT transaction_audit</code> + durable commit I/O.
            </p>
          </div>
          <div className="bottleneck-item">
            <strong>4. Thread Context-Switching &amp; Coordination</strong>
            <p className="muted">
              Beyond CPU core and DB connection limits, adding threads increases OS scheduling and lock-queue handoff latency (`avgLatencyMs` rises while `TPS` plateaus).
            </p>
          </div>
        </div>
      </div>
    </div>
  );
}
