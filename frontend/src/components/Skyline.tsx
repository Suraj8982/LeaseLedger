import type { CSSProperties } from 'react';

type Size = { w: number; d: number; h: number; x: number; z: number; cols: number; rows: number };

const TOWERS: Size[] = [
  { w: 124, d: 124, h: 264, x: -8, z: -30, cols: 4, rows: 8 },
  { w: 92, d: 92, h: 156, x: 122, z: 34, cols: 3, rows: 5 },
  { w: 84, d: 84, h: 108, x: -112, z: 66, cols: 3, rows: 3 },
];

/** A fixed, scattered-looking mix: mostly paid, some due, a few overdue. */
function statusOf(n: number): string {
  const k = (n * 37 + 11) % 23;
  return k < 2 ? 'overdue' : k < 9 ? 'due' : 'paid';
}

function Face({ side, cols, rows, seed }: { side: string; cols: number; rows: number; seed: number }) {
  return (
    <div className={`face ${side}`} style={{ '--cols': cols, '--rows': rows } as CSSProperties}>
      {Array.from({ length: cols * rows }, (_, i) => (
        <i key={i} className={statusOf(seed + i)} />
      ))}
    </div>
  );
}

/** Apartment buildings drawn with CSS 3D transforms: each lit window is a rent payment. Decorative. */
export function Skyline() {
  return (
    <div className="city" aria-hidden="true">
      <div className="ground" />
      {TOWERS.map((t, i) => (
        <div key={i} className="tower"
             style={{ '--w': `${t.w}px`, '--d': `${t.d}px`, '--h': `${t.h}px`, '--x': `${t.x}px`, '--z': `${t.z}px` } as CSSProperties}>
          <Face side="front" cols={t.cols} rows={t.rows} seed={i * 50} />
          <Face side="right" cols={t.cols} rows={t.rows} seed={i * 50 + 25} />
          <div className="face roof" />
        </div>
      ))}
    </div>
  );
}
