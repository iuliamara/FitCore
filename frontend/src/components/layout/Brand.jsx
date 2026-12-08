import { Activity } from 'lucide-react'

export default function Brand() {
  return <>
    <span className="brand-mark"><Activity size={21} strokeWidth={2.5} aria-hidden="true" /></span>
    <span className="brand-wordmark">Fit<span>Core</span></span>
  </>
}
