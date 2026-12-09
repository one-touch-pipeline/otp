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

/* global module -- CommonJS export, so the Node test runner can load this file without a bundler */

/**
 * Unique values for Cypress tests.
 *
 * A value that a test enters must be distinguishable from the data that already exists (e.g. the seed data of the
 * dev database): a page does not save an unchanged value, so no success toast is shown, and `contains()` matches
 * other table cells that happen to contain a short value. Short random numbers are neither unique nor distinguishable,
 * therefore `random` is not allowed in Cypress code.
 *
 * The values are built from the time the module is loaded and a counter, so a spec run gets values different from the
 * previous runs, and consecutive calls never return the same value as long as the number of digits leaves enough room.
 * The clock is read only once: adding the elapsed time to the counter could make a later call repeat an earlier value.
 */

const seed = Date.now();
let counter = 0;

/**
 * Returns a string of exactly `digits` digits without a leading zero.
 *
 * @param {number} digits number of digits, between 1 and 15
 * @returns {string}
 */
const uniqueNumber = (digits) => {
  'use strict';

  if (!Number.isInteger(digits) || digits < 1 || digits > 15) {
    throw new Error(`digits must be an integer between 1 and 15, but was ${digits}`);
  }
  const lowest = 10 ** (digits - 1);
  const range = 9 * lowest;
  counter += 1;
  return String(lowest + ((seed + counter) % range));
};

/**
 * Returns `prefix` followed by 8 unique digits.
 *
 * @param {string} prefix
 * @returns {string}
 */
const uniqueName = (prefix) => {
  'use strict';

  return `${prefix}${uniqueNumber(8)}`;
};

module.exports = { uniqueNumber, uniqueName };
