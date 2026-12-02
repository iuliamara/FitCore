export const entitlementLabels = {
  GYM_ACCESS: 'Acces sală',
  GROUP_CLASS_BOOKING: 'Rezervări clase de grup',
  PERSONAL_TRAINER_REQUEST: 'Solicitări antrenor personal',
  PERSONALIZED_TRAINING_PROGRAM: 'Plan personalizat de antrenament',
}
export const validityLabels = { ACTIVE: 'Activ', EXPIRED: 'Expirat', FUTURE: 'Programat', ENDED: 'Încheiat', REPLACED: 'Înlocuit' }
const maxBani = 999999999999n
const wholeRon = new Intl.NumberFormat('ro-RO', { maximumFractionDigits: 0 })

export function parseRonToBani(text) {
  const match = String(text).trim().match(/^(\d+)(?:[.,](\d{1,2}))?$/)
  if (!match) throw new Error('Prețul trebuie să aibă cel mult două zecimale.')
  const bani = BigInt(match[1]) * 100n + BigInt((match[2] || '').padEnd(2, '0'))
  if (bani <= 0n || bani > maxBani) throw new Error('Prețul trebuie să fie pozitiv și cel mult 9.999.999.999,99 RON.')
  return Number(bani)
}
export function formatMoney(bani, currency = 'RON') {
  if (bani == null) return 'Preț istoric necunoscut'
  const amount = BigInt(bani)
  return wholeRon.format(amount / 100n) + ',' + String(amount % 100n).padStart(2, '0') + ' ' + currency
}
export function moneyInput(bani) {
  const amount = BigInt(bani)
  return String(amount / 100n) + '.' + String(amount % 100n).padStart(2, '0')
}
export function formatMembershipTime(iso) {
  return new Intl.DateTimeFormat('ro-RO', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'UTC' }).format(new Date(iso)) + ' UTC'
}
