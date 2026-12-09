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

# Require the colon of jQuery pseudo classes in Cypress selector filters

`local/require-jquery-pseudo-class-colon` reports selectors passed to `.not()`,
`.filter()`, `.is()`, `.find()` and `.children()` that use the name of a jQuery or
CSS pseudo class without its leading colon. It runs on Cypress E2E and support
files through `npm run lint`.

Without the colon, `'disabled'` is a tag selector for a `<disabled>` element, which
does not exist. `.not('disabled')` then removes nothing, and a test may click a
disabled button depending on the data and the order of the rows.

Reported examples:

```javascript
cy.get('form button').not('disabled').first().click();
cy.get('input').filter('checked');
cy.get('ul').find('li first');
cy.get('tr').children('disabled, hidden');
```

Accepted examples:

```javascript
cy.get('form button').not(':disabled').first().click();
cy.get('button').not('.disabled');
cy.get('button').not('[disabled]');
cy.get('td').filter(':contains("first last")');
```

The checked names are `disabled`, `enabled`, `checked`, `selected`, `visible`,
`hidden`, `focus`, `empty`, `first`, `last`, `even` and `odd`, in any letter case.
The rule splits the selector at commas and combinators (whitespace, `>`, `+`, `~`)
and reports every part that starts with one of these names as its element name, for
example `'button disabled'` or `'disabled:visible'`. Text inside quotes, parentheses
and brackets is not checked, and escaped characters such as `'#a\\ disabled'` do not
separate selectors. A hexadecimal escape such as `'#\\31 disabled'` also includes one
following whitespace.

`npm run lint-fix` inserts the missing colon. A string with escape sequences or a
template literal with CRLF line breaks is only reported and has to be fixed manually.

The rule only checks string literals and template literals without expressions.
Variables, other methods such as `cy.get()` or `.closest()`, and pseudo class
arguments such as `':not(disabled)'` are not checked. Lodash chains that start with
`_`, `Cypress._` or contain `.chain()` are skipped, also with bracket access such as
`Cypress['_']`, because lodash treats a string argument as a property name, for
example `Cypress._(rows).filter('hidden')`.
