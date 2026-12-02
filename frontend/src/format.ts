const aed = new Intl.NumberFormat('en-AE', { style: 'currency', currency: 'AED' });
const date = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });

export function formatAed(amount: number): string {
  return aed.format(amount);
}

/** "2027-03-12" -> "12 Mar 2027". Parsed as a calendar date, so no time zone can shift it. */
export function formatDate(isoDate: string): string {
  const [y, m, d] = isoDate.split('-').map(Number);
  return date.format(new Date(y, m - 1, d));
}
