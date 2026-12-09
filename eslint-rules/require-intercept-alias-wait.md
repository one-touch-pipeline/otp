<!--
  ~ Copyright 2011-2026 The OTP authors
  ~
  ~ Permission is hereby granted, free of charge, to any person obtaining a copy
  ~ of this software and associated documentation files (the "Software"), to deal
  ~ in the Software without restriction, including without limitation the rights
  ~ to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
  ~ copies of the Software, and to permit persons to whom the Software is
  ~ furnished to do so, subject to the following conditions:
  ~
  ~ The above copyright notice and this permission notice shall be included in all
  ~ copies or substantial portions of the Software.
  ~
  ~ THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
  ~ IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
  ~ FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
  ~ AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
  ~ LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
  ~ OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
  ~ SOFTWARE.
  -->

# Require every Cypress intercept alias to be awaited

`local/require-intercept-alias-wait` reports intercept aliases that are registered
with `cy.intercept(...).as('<alias>')` but never awaited by the test that registers
them. It runs on Cypress E2E files through `npm run lint`.

A request that is not awaited can still be running when the test ends. It then runs
into the next test, which sees a changed page or data state, or it is cancelled by
the next `cy.visit`. Both lead to tests that fail randomly and in a different place
than the cause. This was one of the causes of the flaky tests fixed in otp-3083.
Together with `local/require-cypress-response-status`, which checks the status of
every `cy.wait`, every registered request is awaited and checked.

Accepted in the same test:

```javascript
cy.intercept('POST', '**/updateWorkflow*').as('updateWorkflow');
cy.get('#save').click();
cy.wait('@updateWorkflow').its('response.statusCode').should('eq', 200);
```

The rule accepts `cy.wait('@x')`, `cy.wait('@x.2')`, alias arrays such as
`cy.wait(['@x', '@y'])`, `cy.get('@x.all')` and
`['@x', '@y'].forEach((alias) => { cy.wait(alias); })`. Waits inside callbacks of the
test and in helper functions of the same file that the test calls or passes as a
callback, e.g. `.then(waitForX)`, count as well, also across several levels. A helper
that is only defined but never used does not count. `cy.get('@x')` without `.all`
does not count.

An alias registered in a helper function is accepted when the helper waits for it
or when every test or hook calling the helper waits for it.

## Aliases registered in hooks

An alias registered in `before` or `beforeEach` is accepted when the hook waits for
it. Otherwise every test of the surrounding `describe`/`context`, including nested
ones, has to wait for it, either itself or in a `beforeEach`/`afterEach` of a
`describe`/`context` between the hook and the test. Each test that does not wait is
reported at its `it(...)`, and the message names the alias and the line of the hook.

When only some tests send the request, register the intercept in these tests instead
of the hook, or in a helper that registers, triggers and waits.

## A request that must not happen

When a test checks that a request is not sent, assert that at the end of the test:

```javascript
cy.intercept('/metadataImport/validatePathsOrFiles*').as('validate');
cy.visit('/metadataImport/index');
cy.get('#validate-btn').should('not.be.disabled');
cy.get('@validate.all').should('have.length', 0);
```

## Limitations

The rule only checks what it can resolve statically within one file:

- Dynamic aliases (`.as(name)`, template literals, `req.alias = ...`) are ignored.
- Waits in custom commands or helpers of other files are not seen.
- Aliases passed to a helper as a parameter are not resolved.

In these cases disable the rule for the single line and give the reason after `--`.
Never disable it for a whole file.

```javascript
// eslint-disable-next-line local/require-intercept-alias-wait -- awaited by cy.checkDownloadByContent
cy.intercept('/download*').as('download');
```

Run the rule tests with `npm run test-eslint-rules`.
