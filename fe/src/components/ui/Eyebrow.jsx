export default function Eyebrow({ tone = 'light', className = '', children }) {
  const color = tone === 'dark' ? 'text-white/60' : 'text-primary'
  return <p className={`text-xs font-bold uppercase tracking-[0.12em] ${color} ${className}`}>{children}</p>
}
