export function redirectToCheckout(target) {
  if (typeof target !== 'string' || /\p{Cc}/u.test(target) ||
      !/^https:\/\/checkout\.stripe\.com(?::443)?\/[cg]\/pay\/cs_test_[A-Za-z0-9_]+$/.test(target.split(/[?#]/, 1)[0])) {
    throw new Error('Invalid Stripe Checkout URL')
  }
  window.location.assign(target)
}
