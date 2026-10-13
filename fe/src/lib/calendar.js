/** First and last day (YYYY-MM-DD) of the Monday-based 6-week grid that shows the month (a dayjs value). */
export function monthGridRange(month) {
  const start = month.startOf('month').startOf('isoWeek')
  return { from: start.format('YYYY-MM-DD'), to: start.add(41, 'day').format('YYYY-MM-DD') }
}
