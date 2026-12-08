import type { PointerEvent, ReactNode } from 'react';

/**
 * Tilts its contents towards the mouse. It only writes two CSS variables; styles.css
 * decides what moves, and leaves everything still for people who ask for reduced motion.
 * Touch is ignored, so it never gets in the way of scrolling.
 */
export function Tilt({ className, children }: { className: string; children: ReactNode }) {
  function move(event: PointerEvent<HTMLDivElement>) {
    if (event.pointerType !== 'mouse') return;
    const el = event.currentTarget;
    const box = el.getBoundingClientRect();
    // -1 at one edge, 0 in the middle, 1 at the other.
    el.style.setProperty('--px', String(((event.clientX - box.left) / box.width) * 2 - 1));
    el.style.setProperty('--py', String(((event.clientY - box.top) / box.height) * 2 - 1));
  }

  function reset(event: PointerEvent<HTMLDivElement>) {
    event.currentTarget.style.removeProperty('--px');
    event.currentTarget.style.removeProperty('--py');
  }

  return (
    <div className={className} onPointerMove={move} onPointerLeave={reset}>
      {children}
    </div>
  );
}
