/** A coloured status word: "vacant", "in progress", "overdue"... Colours are in styles.css. */
export function StatusBadge({ status }: { status: string }) {
  const value = status.toLowerCase();
  return <span className={`status status-${value}`}>{value.replace('_', ' ')}</span>;
}
