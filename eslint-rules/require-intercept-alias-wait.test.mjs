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

import rule from './require-intercept-alias-wait.mjs';

RuleTester.describe = describe;
RuleTester.it = it;

const ruleTester = new RuleTester();

const missingWait = alias => ({ messageId: 'missingWait', data: { alias } });
const missingHookAliasWait = (alias, line) => ({ messageId: 'missingHookAliasWait', data: { alias, line } });

ruleTester.run('require-intercept-alias-wait', rule, {
  valid: [
    // waits in the same test
    "it('t', () => { cy.intercept('/x').as('x'); cy.wait('@x'); });",
    "it('t', () => { cy.intercept('/x').as('x'); cy.wait('@x.2'); });",
    "it('t', () => { cy.intercept('/x').as('x'); cy.intercept('/y').as('y'); cy.wait(['@x', '@y']); });",
    "it('t', () => { cy.intercept('/x').as('x'); cy.get('@x.all').should('have.length', 0); });",
    "it('t', () => { cy.intercept('POST', '/x').as('x'); cy.get('a').click().then(() => { cy.wait('@x'); }); });",
    // waits in helpers of the same file, also transitive and recursive
    "function waitForX() { cy.wait('@x'); }\nit('t', () => { cy.intercept('/x').as('x'); waitForX(); });",
    "const waitForX = () => { cy.wait('@x'); };\nit('t', () => { cy.intercept('/x').as('x'); waitForX(); });",
    "const inner = () => cy.wait('@x');\nconst outer = () => { inner(); };\n" +
      "it('t', () => { cy.intercept('/x').as('x'); outer(); });",
    "function a() { b(); cy.wait('@x'); }\nfunction b() { a(); }\n" +
      "it('t', () => { cy.intercept('/x').as('x'); b(); });",
    "it('t', () => { cy.intercept('/x').as('x'); const request = cy.wait('@x'); request.its('response'); });",
    "it('t', () => { cy.intercept('/x').as('x'); const waitForX = () => cy.wait('@x'); waitForX(); });",
    // a helper that waits, passed as a callback
    "const waitForX = () => cy.wait('@x');\n" +
      "it('t', () => { cy.intercept('/x').as('x'); cy.visit('/').then(waitForX); });",
    "it('t', () => { cy.intercept('/x').as('x'); function waitForX() { cy.wait('@x'); } " +
      "cy.visit('/').then(waitForX); });",
    // forEach over an alias array
    "it('t', () => { cy.intercept('/a').as('a'); cy.intercept('/b').as('b'); " +
      "['@a', '@b'].forEach((alias) => { cy.wait(alias); }); });",
    "const waitForAll = () => { ['@a', '@b'].forEach((alias) => { cy.wait(alias).its('response.statusCode'); }); };\n" +
      "it('t', () => { cy.intercept('/a').as('a'); cy.intercept('/b').as('b'); waitForAll(); });",
    // modifiers
    "it.skip('t', () => { cy.intercept('/x').as('x'); cy.wait('@x'); });",
    "describe.only('d', () => { it.only('t', () => { cy.intercept('/x').as('x'); cy.wait('@x'); }); });",
    // dynamic aliases are ignored
    "it('t', () => { cy.intercept('/x').as(name); });",
    "it('t', () => { cy.intercept('/x').as(`x${i}`); });",
    "it('t', () => { cy.intercept('/x', (req) => { req.alias = 'x'; }); });",
    // registered in a helper
    "const load = () => { cy.intercept('/x').as('x'); cy.visit('/'); cy.wait('@x'); };\nit('t', () => { load(); });",
    "const register = () => { cy.intercept('/x').as('x'); };\n" +
      "it('t1', () => { register(); cy.wait('@x'); });\nit('t2', () => { register(); cy.get('@x.all'); });",
    "const register = () => { cy.intercept('/x').as('x'); };\n" +
      "it('t', () => { cy.visit('/').then(register); cy.wait('@x'); });",
    "it('t', () => { const register = () => { cy.intercept('/x').as('x'); }; cy.visit('/').then(register); " +
      "cy.wait('@x'); });",
    // registered in a hook
    "describe('d', () => { beforeEach(() => { cy.intercept('/x').as('x'); cy.visit('/'); cy.wait('@x'); }); " +
      "it('t', () => {}); });",
    "describe('d', () => { beforeEach(() => { cy.intercept('/x').as('x'); }); " +
      "it('t1', () => { cy.wait('@x'); }); it('t2', () => { cy.get('@x.all'); }); });",
    "describe('d', () => { before(() => { cy.intercept('/x').as('x'); }); " +
      "context('c', () => { beforeEach(() => { cy.wait('@x'); }); it('t', () => {}); }); });",
    "describe('d', () => { beforeEach(() => { cy.intercept('/x').as('x'); }); " +
      "afterEach(() => { cy.wait('@x'); }); it('t', () => {}); });",
    // other objects are no intercepts
    "it('t', () => { cy.get('table').as('table'); });",
    "it('t', () => { other.intercept('/x').as('x'); });",
    // a documented exception
    "it('t', () => {\n  // eslint-disable-next-line rule-to-test/require-intercept-alias-wait -- reason\n" +
      "  cy.intercept('/x').as('x');\n});"
  ],
  invalid: [
    { code: "it('t', () => { cy.intercept('/x').as('x'); });", errors: [missingWait('x')] },
    { code: "it('t', () => { cy.intercept('/x').as('x'); cy.get('@x'); });", errors: [missingWait('x')] },
    { code: "it('t', () => { cy.intercept('/x').as('x'); cy.wait('@other'); });", errors: [missingWait('x')] },
    {
      code: "it('t1', () => { cy.intercept('/x').as('x'); });\nit('t2', () => { cy.wait('@x'); });",
      errors: [missingWait('x')]
    },
    {
      code: "it.skip('t', () => { cy.intercept('/x').as('x'); });\ncontext.only('c', () => { " +
        "it('t', () => { cy.intercept('/y').as('y'); }); });",
      errors: [missingWait('x'), missingWait('y')]
    },
    {
      code: "const waitForOther = () => { cy.wait('@other'); };\n" +
        "it('t', () => { cy.intercept('/x').as('x'); waitForOther(); });",
      errors: [missingWait('x')]
    },
    {
      code: "['@a'].forEach((alias) => { cy.log(alias); });\n" +
        "it('t', () => { cy.intercept('/a').as('a'); ['@a'].forEach((alias) => { cy.log(alias); }); });",
      errors: [missingWait('a')]
    },
    // a helper that waits but is never used
    {
      code: "it('t', () => { cy.intercept('/x').as('x'); const unused = () => cy.wait('@x'); });",
      errors: [missingWait('x')]
    },
    {
      code: "it('t', () => { cy.intercept('/x').as('x'); function unused() { cy.wait('@x'); } });",
      errors: [missingWait('x')]
    },
    // registered in a helper, not every caller waits
    {
      code: "const register = () => { cy.intercept('/x').as('x'); };\n" +
        "it('t1', () => { register(); cy.wait('@x'); });\nit('t2', () => { register(); });",
      errors: [missingWait('x')]
    },
    // registered in a helper that is passed as a callback
    {
      code: "const register = () => { cy.intercept('/x').as('x'); };\n" +
        "it('t', () => { cy.visit('/').then(register); });",
      errors: [missingWait('x')]
    },
    {
      code: "it('t', () => { const register = () => { cy.intercept('/x').as('x'); }; " +
        "cy.visit('/').then(register); });",
      errors: [missingWait('x')]
    },
    // registered in an after hook
    { code: "afterEach(() => { cy.intercept('/x').as('x'); });\nit('t', () => {});", errors: [missingWait('x')] },
    // hook alias: every test without a wait is reported
    {
      code: "describe('d', () => {\n  beforeEach(() => { cy.intercept('/x').as('x'); });\n" +
        "  it('t1', () => { cy.wait('@x'); });\n  it('t2', () => {});\n  it('t3', () => { cy.wait('@x'); });\n});",
      errors: [{ ...missingHookAliasWait('x', '2'), line: 4 }]
    },
    {
      code: "describe('d', () => {\n  before(() => { cy.intercept('/x').as('x'); });\n" +
        "  context('c', () => { it('t1', () => {}); });\n  it.skip('t2', () => {});\n});",
      errors: [{ ...missingHookAliasWait('x', '2'), line: 3 }, { ...missingHookAliasWait('x', '2'), line: 4 }]
    },
    {
      code: "describe('d', () => {\n  beforeEach(() => { cy.intercept('/x').as('x'); });\n" +
        "  context('c', () => { beforeEach(() => { cy.wait('@x'); }); it('t1', () => {}); });\n" +
        "  it('t2', () => {});\n});",
      errors: [{ ...missingHookAliasWait('x', '2'), line: 4 }]
    }
  ]
});
