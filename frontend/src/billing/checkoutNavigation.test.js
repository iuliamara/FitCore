import { expect, it } from 'vitest'
import { checkoutTarget } from './checkoutNavigation'
it('accepts Stripe-hosted HTTPS Checkout', () => expect(checkoutTarget('https://checkout.stripe.com/c/pay/cs_test_fixture')).toBe('https://checkout.stripe.com/c/pay/cs_test_fixture'))
it.each(['http://checkout.stripe.com/c/pay/x', 'https://checkout.stripe.com.evil.test/c/pay/x', 'https://example.test/c/pay/x', 'https://user:pass@checkout.stripe.com/c/pay/x', 'https://checkout.stripe.com/other', '/relative'])('rejects unsafe navigation %s', url => expect(() => checkoutTarget(url)).toThrow())
