import { describe, expect, it } from 'vitest'
import { formatMoney, parseRonToBani, moneyInput } from './membership'

describe('exact RON amounts', () => {
  it.each([['19.99', 1999], ['0,29', 29], ['0.01', 1], ['450', 45000], ['9999999999.99', 999999999999]])('converts %s without floating point arithmetic', (text, amount) => {
    expect(parseRonToBani(text)).toBe(amount)
    expect(parseRonToBani(moneyInput(amount))).toBe(amount)
  })
  it.each(['0', '-1', '1.999', '1e2', 'NaN', 'Infinity', '', '10000000000', '1,2.3'])('rejects unsupported amount %s', text => {
    expect(() => parseRonToBani(text)).toThrow()
  })
  it('displays exact bani and explicitly unknown historical prices', () => {
    expect(formatMoney(1999)).toBe('19,99 RON')
    expect(formatMoney(29)).toBe('0,29 RON')
    expect(formatMoney(null)).toBe('Preț istoric necunoscut')
  })
})
