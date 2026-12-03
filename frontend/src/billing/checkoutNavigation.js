export function checkoutTarget(url) {
  const target = new URL(url)
  if (target.protocol !== 'https:' || target.hostname !== 'checkout.stripe.com' || target.port || target.username || target.password || !target.pathname.startsWith('/c/pay/')) throw new Error('Checkout URL invalid')
  return target.href
}
export function openHostedCheckout(url) { window.location.assign(checkoutTarget(url)) }
