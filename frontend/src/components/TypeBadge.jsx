import { categories } from '../categories.js'

export default function TypeBadge({ type }) {
  const { label, icon: Icon, color } = categories[type] ?? {}
  return (
    <span className={`inline-flex items-center gap-1 rounded-full border border-current/30 bg-white/5 px-2.5 py-0.5 text-[0.7rem] font-semibold tracking-wide ${color || 'text-slate-300'}`}>
      {Icon && <Icon size={13} aria-hidden="true" />}
      {label || type}
    </span>
  )
}
