import { useState } from 'react'
import Tabs from './Tabs.jsx'

const columnName = (index) => {
  let name = ''
  for (let n = index + 1; n > 0; n = Math.floor((n - 1) / 26)) name = String.fromCharCode(65 + ((n - 1) % 26)) + name
  return name
}

// Read-only spreadsheet preview: sheet tabs, A/B/C… column headers, row numbers; scrolls inside itself
// sheets: [{ name, rows: string[][], totalRows, totalColumns }]
export default function SheetPreview({ sheets }) {
  const [active, setActive] = useState(0)
  const sheet = sheets[Math.min(active, sheets.length - 1)]
  if (!sheet) return <p className="text-sm text-ink-muted">Tệp không có trang tính nào.</p>
  const width = Math.max(1, ...sheet.rows.map((r) => r.length))
  return (
    <div className="flex flex-col gap-3">
      {sheets.length > 1 && <Tabs tabs={sheets.map((s, i) => ({ value: i, label: s.name }))} value={active} onChange={setActive} />}
      <div className="max-h-[55dvh] overflow-auto rounded-2xl border border-line">
        <table className="border-collapse text-xs">
          <thead className="sticky top-0 z-10">
            <tr className="bg-[#f1f5f9]">
              <th className="sticky left-0 bg-[#f1f5f9] px-2 py-1.5" aria-label="Số dòng" />
              {Array.from({ length: width }, (_, c) => (
                <th key={c} scope="col" className="min-w-20 border-l border-line px-2 py-1.5 font-semibold text-ink-muted">
                  {columnName(c)}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {sheet.rows.map((row, r) => (
              <tr key={r} className="border-t border-line/70">
                <th scope="row" className="sticky left-0 bg-[#f8fafc] px-2 py-1 text-right font-semibold text-ink-muted tabular-nums">
                  {r + 1}
                </th>
                {Array.from({ length: width }, (_, c) => (
                  <td key={c} className="max-w-56 truncate border-l border-line/70 px-2 py-1 text-ink" title={row[c] || undefined}>
                    {row[c]}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {(sheet.totalRows > sheet.rows.length || sheet.totalColumns > width) && (
        <p className="text-xs text-ink-muted">
          Chỉ xem trước {sheet.rows.length}/{sheet.totalRows} dòng và {width}/{sheet.totalColumns} cột đầu. Tệp xuất có đủ dữ liệu.
        </p>
      )}
    </div>
  )
}
