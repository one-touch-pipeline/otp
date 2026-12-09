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

import { describe, it } from 'node:test';
import { RuleTester } from 'eslint';

import rule from './no-local-date-getters.mjs';

RuleTester.describe = describe;
RuleTester.it = it;

const ruleTester = new RuleTester();

const invalid = (code, method, utcMethod, output) => ({
  code,
  output: null,
  errors: [{
    messageId: 'useUtc',
    data: { method, utcMethod },
    suggestions: [{ messageId: 'replaceWithUtc', data: { method, utcMethod }, output }]
  }]
});

const simpleCases = [
  'getFullYear', 'getMonth', 'getDay', 'getHours', 'getMinutes', 'getSeconds',
  'setFullYear', 'setMonth', 'setDate', 'setHours', 'setMinutes', 'setSeconds'
].map((method) => {
  const utcMethod = method.replace(/^(get|set)/, '$1UTC');
  return invalid(`date.${method}(1);`, method, utcMethod, `date.${utcMethod}(1);`);
});

ruleTester.run('no-local-date-getters', rule, {
  valid: [
    'new Date().getUTCFullYear();',
    'date.getUTCMonth();',
    'date.getUTCDate();',
    'date.getUTCDay();',
    'date.setUTCHours(0);',
    'date.getMilliseconds();',
    'date.setMilliseconds(0);',
    'date.getTime();',
    'Date.now();',
    'new Date().toISOString();',
    'const getter = date.getDate;',
    'getDate();',
    'date[method]();',
    'date[`getDate`]();',
    '// eslint-disable-next-line rule-to-test/no-local-date-getters -- Local time is intended here\n' +
      'date.getDate();'
  ],
  invalid: [
    invalid('new Date().getDate();', 'getDate', 'getUTCDate', 'new Date().getUTCDate();'),
    invalid("date['getMonth']();", 'getMonth', 'getUTCMonth', "date['getUTCMonth']();"),
    invalid('date["getMonth"]();', 'getMonth', 'getUTCMonth', 'date["getUTCMonth"]();'),
    invalid('date?.getHours();', 'getHours', 'getUTCHours', 'date?.getUTCHours();'),
    invalid('date.getHours?.();', 'getHours', 'getUTCHours', 'date.getUTCHours?.();'),
    ...simpleCases
  ]
});
