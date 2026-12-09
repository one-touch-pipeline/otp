/*
 * Copyright 2011-2026 The OTP authors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

import { describe, it, mock } from 'node:test';
import assert from 'node:assert/strict';

import uniqueValues from './uniqueValues.js';

const { uniqueNumber, uniqueName } = uniqueValues;

describe('uniqueNumber', () => {
  for (const digits of [1, 2, 3, 6, 8, 15]) {
    it(`returns ${digits} digits without a leading zero`, () => {
      assert.match(uniqueNumber(digits), new RegExp(`^[1-9][0-9]{${digits - 1}}$`));
    });
  }

  it('returns the successor of the previous value, also while the clock advances', () => {
    let now = Date.now();
    mock.method(Date, 'now', () => now);
    try {
      let previous = Number(uniqueNumber(3));
      // 1000 calls pass the highest value 999 once, the successor of 999 is the lowest value 100
      for (let call = 0; call < 1000; call += 1) {
        now += 899;
        const current = Number(uniqueNumber(3));
        assert.equal(current, previous === 999 ? 100 : previous + 1);
        previous = current;
      }
    } finally {
      mock.restoreAll();
    }
  });

  for (const digits of [0, 16, 2.5, '6', undefined]) {
    it(`rejects ${String(digits)} digits`, () => {
      assert.throws(() => uniqueNumber(digits), /digits must be an integer between 1 and 15/);
    });
  }
});

describe('uniqueName', () => {
  it('returns the prefix followed by 8 digits', () => {
    assert.match(uniqueName('p_'), /^p_[1-9][0-9]{7}$/);
  });

  it('returns different values for consecutive calls', () => {
    assert.notEqual(uniqueName('p_'), uniqueName('p_'));
  });
});
