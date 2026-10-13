export default function Container({ className = '', children }) {
  return <div className={`mx-auto w-full max-w-7xl px-5 sm:px-6 ${className}`}>{children}</div>
}
