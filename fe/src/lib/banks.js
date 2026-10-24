// Common VietQR bank BINs (napas.com.vn): [bin, short name]
export const BANKS = [
  ['970436', 'Vietcombank'],
  ['970415', 'VietinBank'],
  ['970418', 'BIDV'],
  ['970405', 'Agribank'],
  ['970407', 'Techcombank'],
  ['970422', 'MB Bank'],
  ['970416', 'ACB'],
  ['970432', 'VPBank'],
  ['970423', 'TPBank'],
  ['970403', 'Sacombank'],
]

/** Short name of a bank BIN from the list, or null when unknown. */
export const bankName = (bin) => BANKS.find(([b]) => b === bin)?.[1] ?? null

/**
 * VietQR image URL (img.vietqr.io, compact2) for a preview without amount; null while the BIN is not 6 digits or the
 * account number is shorter than 4 characters.
 */
export function vietQrPreviewUrl({ bankBin, accountNumber, accountHolderName, addInfo }) {
  const bin = String(bankBin ?? '').trim()
  const account = String(accountNumber ?? '').trim()
  if (!/^\d{6}$/.test(bin) || account.length < 4) return null
  const params = new URLSearchParams()
  if (accountHolderName?.trim()) params.set('accountName', accountHolderName.trim())
  if (addInfo) params.set('addInfo', addInfo)
  const query = params.toString()
  return `https://img.vietqr.io/image/${encodeURIComponent(bin)}-${encodeURIComponent(account)}-compact2.png${query ? `?${query}` : ''}`
}
