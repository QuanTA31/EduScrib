// Table on md+, stacked cards on mobile (no page-level horizontal scroll).
// columns: [{ key, header, render?, className?, hideOnMobile?, mobileOnly? }]
export default function DataTable({ columns, rows, rowKey = 'id', onRowClick, empty, mobileTitle }) {
  if (!rows?.length) return empty ?? null

  const cell = (column, row) => (column.render ? column.render(row) : row[column.key])
  const desktopColumns = columns.filter((column) => !column.mobileOnly)

  return (
    <>
      <div className="hidden md:block">
        <table className="w-full text-left text-sm">
          <thead>
            <tr className="bg-table-head">
              {desktopColumns.map((column) => (
                <th
                  key={column.key}
                  scope="col"
                  className={`px-4 py-3 text-[11px] font-bold uppercase tracking-[0.06em] text-ink-muted first:rounded-l-xl last:rounded-r-xl ${column.className ?? ''}`}
                >
                  {column.header}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((row) => (
              <tr
                key={row[rowKey]}
                onClick={onRowClick ? () => onRowClick(row) : undefined}
                className={`border-b border-line/70 last:border-0 ${onRowClick ? 'cursor-pointer hover:bg-primary-soft/40' : ''}`}
              >
                {desktopColumns.map((column) => (
                  <td key={column.key} className={`px-4 py-3 align-middle ${column.className ?? ''}`}>
                    {cell(column, row)}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <ul className="divide-y divide-line md:hidden">
        {rows.map((row) => (
          <li key={row[rowKey]}>
            <div
              role={onRowClick ? 'button' : undefined}
              tabIndex={onRowClick ? 0 : undefined}
              onClick={onRowClick ? () => onRowClick(row) : undefined}
              onKeyDown={onRowClick ? (e) => e.key === 'Enter' && onRowClick(row) : undefined}
              className={`flex flex-col gap-2 px-4 py-3.5 ${onRowClick ? 'active:bg-primary-soft/40' : ''}`}
            >
              {mobileTitle && <div className="font-medium text-ink">{mobileTitle(row)}</div>}
              <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1.5 text-sm">
                {columns
                  .filter((column) => !column.hideOnMobile)
                  .map((column) => (
                    <div key={column.key} className="contents">
                      <dt className="text-xs text-ink-muted">{column.header}</dt>
                      <dd className="min-w-0 text-right text-ink [&>*]:ml-auto">{cell(column, row)}</dd>
                    </div>
                  ))}
              </dl>
            </div>
          </li>
        ))}
      </ul>
    </>
  )
}
