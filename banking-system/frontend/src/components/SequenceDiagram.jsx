import { Fragment } from 'react';

const COL_W = 210;
const ROW_H = 60;
const HEADER_H = 60;
const PAD_X = 10;

const COLORS = {
  ok: '#059669',
  wait: '#d97706',
  err: '#dc2626',
  info: '#2563eb',
};

function splitLines(text) {
  return String(text).split('\n');
}

function TextBlock({ x, y, lines, anchor = 'middle', className = 'seq-label', lineHeight = 14, upward = false }) {
  const total = lines.length;
  return (
    <text x={x} y={y} textAnchor={anchor} className={className}>
      {lines.map((line, i) => (
        <tspan
          key={i}
          x={x}
          dy={i === 0 ? (upward ? -(total - 1) * lineHeight : 0) : lineHeight}
        >
          {line}
        </tspan>
      ))}
    </text>
  );
}

/**
 * Lightweight UML-style sequence diagram rendered as inline SVG.
 *  actors: ['Thread A\n₹7,000', 'Service', ...]
 *  steps : [{ from: 0, to: 2, label: 'text', kind: 'ok' | 'wait' | 'err' | 'info' }]
 *          (from === to renders a note box on that actor's lifeline)
 */
export default function SequenceDiagram({ actors, steps, title }) {
  const width = PAD_X * 2 + COL_W * actors.length;
  const height = HEADER_H + steps.length * ROW_H + 30;
  const x = (i) => PAD_X + COL_W * i + COL_W / 2;

  return (
    <div className="seq-wrap">
      <svg
        className="seq-svg"
        viewBox={`0 0 ${width} ${height}`}
        role="img"
        aria-label={title || 'Sequence diagram'}
      >
        <defs>
          {Object.entries(COLORS).map(([kind, color]) => (
            <marker
              key={kind}
              id={`arrow-${kind}`}
              viewBox="0 0 10 10"
              refX="9"
              refY="5"
              markerWidth="8"
              markerHeight="8"
              orient="auto-start-reverse"
            >
              <path d="M 0 0 L 10 5 L 0 10 z" fill={color} />
            </marker>
          ))}
        </defs>

        {/* Actors + lifelines */}
        {actors.map((actor, i) => {
          const lines = splitLines(actor);
          return (
            <Fragment key={i}>
              <line
                x1={x(i)}
                y1={HEADER_H - 4}
                x2={x(i)}
                y2={height - 10}
                className="seq-lifeline"
              />
              <rect
                x={x(i) - (COL_W - 50) / 2}
                y={6}
                width={COL_W - 50}
                height={HEADER_H - 14}
                rx={8}
                className="seq-actor-box"
              />
              <TextBlock
                x={x(i)}
                y={lines.length > 1 ? 26 : 34}
                lines={lines}
                className="seq-actor-text"
              />
            </Fragment>
          );
        })}

        {/* Steps */}
        {steps.map((step, i) => {
          const y = HEADER_H + 34 + i * ROW_H;
          const kind = step.kind || 'ok';
          const color = COLORS[kind];
          const lines = splitLines(step.label);
          lines[0] = `${i + 1}. ${lines[0]}`;

          if (step.from === step.to) {
            const w = Math.min(COL_W * 2 - 30, width - 8);
            const h = 16 + lines.length * 15;
            const left = Math.min(Math.max(x(step.from) - w / 2, 4), width - w - 4);
            return (
              <g key={i}>
                <rect
                  x={left}
                  y={y - h / 2}
                  width={w}
                  height={h}
                  rx={7}
                  fill={`${color}1f`}
                  stroke={color}
                  strokeWidth={1.5}
                />
                <TextBlock
                  x={left + w / 2}
                  y={y - ((lines.length - 1) * 15) / 2 + 4}
                  lines={lines}
                  className="seq-note-text"
                  lineHeight={15}
                />
              </g>
            );
          }

          const x1 = x(step.from);
          const x2 = x(step.to);
          return (
            <g key={i}>
              <line
                x1={x1}
                y1={y}
                x2={x2}
                y2={y}
                stroke={color}
                strokeWidth={2}
                strokeDasharray={kind === 'wait' ? '6 4' : undefined}
                markerEnd={`url(#arrow-${kind})`}
              />
              <TextBlock
                x={(x1 + x2) / 2}
                y={y - 9}
                lines={lines}
                className="seq-label"
                upward
              />
            </g>
          );
        })}
      </svg>
    </div>
  );
}
