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

import rule from './require-jquery-pseudo-class-colon.mjs';

RuleTester.describe = describe;
RuleTester.it = it;

const ruleTester = new RuleTester();

const missing = (...names) => names.map(name => ({ messageId: 'missingColon', data: { name } }));

ruleTester.run('require-jquery-pseudo-class-colon', rule, {
  valid: [
    "cy.get('form.restart-step-form button').not(':disabled').first().click();",
    "cy.get('input').filter(':checked');",
    "cy.get('li').is(':first');",
    "cy.get('select').find('option:selected');",
    "cy.get('tr').children('td:last');",
    // classes, ids, attributes and other element names
    "cy.get('button').not('.disabled');",
    "cy.get('li').filter('#first');",
    "cy.get('button').not('[disabled]');",
    "cy.get('form').find('button');",
    "cy.get('form').children('input, select');",
    // names inside quotes, parentheses and brackets
    "cy.get('td').filter(':contains(\"first last\")');",
    "cy.get('a').filter('[title=\"a, disabled\"]');",
    "cy.get('button').not(':not(.disabled)');",
    // escaped characters are part of the name and do not separate selectors
    "$el.not('#a\\\\ disabled');",
    "$el.not('disabled\\\\,x');",
    // a hex escape includes one following whitespace
    "$el.not('#\\\\31 disabled');",
    "$el.not('a\\\\31 disabled');",
    "$el.not('#\\\\31\\tdisabled');",
    // lodash chains use strings as property shorthands
    "Cypress._(rows).filter('hidden');",
    "_(rows).find('visible');",
    "_.chain(rows).filter('checked').value();",
    "wrapper.chain().find('selected');",
    "Cypress['_'](rows).filter('hidden').value();",
    "wrapper['chain']().find('selected');",
    // other names that only start with or resemble a pseudo class name
    "cy.get('div').find('disabledButton');",
    "cy.get('tr').filter('first-row');",
    // dynamic arguments
    'cy.get(selector).not(state);',
    'cy.get(selector).not(`${state}`);',
    'cy.get(selector).filter((index, element) => element.disabled);',
    // other methods and calls without argument
    "cy.get('disabled');",
    "cy.get('td').closest('disabled');",
    "obj[method]('disabled');",
    'cy.get(selector).children();'
  ],
  invalid: [
    {
      code: "cy.get('form.restart-step-form button').not('disabled').first().click();",
      output: "cy.get('form.restart-step-form button').not(':disabled').first().click();",
      errors: missing('disabled')
    },
    { code: "$el.not('disabled');", output: "$el.not(':disabled');", errors: missing('disabled') },
    { code: "$el.filter('checked');", output: "$el.filter(':checked');", errors: missing('checked') },
    { code: "$el.is('visible');", output: "$el.is(':visible');", errors: missing('visible') },
    { code: "$el.find('option selected');", output: "$el.find('option :selected');", errors: missing('selected') },
    { code: "$el.children('focus');", output: "$el.children(':focus');", errors: missing('focus') },
    { code: "$el['not']('enabled');", output: "$el['not'](':enabled');", errors: missing('enabled') },
    { code: "$el.not('disabled, .foo');", output: "$el.not(':disabled, .foo');", errors: missing('disabled') },
    { code: "$el.not('button disabled');", output: "$el.not('button :disabled');", errors: missing('disabled') },
    { code: "$el.filter('li > first');", output: "$el.filter('li > :first');", errors: missing('first') },
    { code: "$el.filter('a + last');", output: "$el.filter('a + :last');", errors: missing('last') },
    { code: "$el.filter('a ~ empty');", output: "$el.filter('a ~ :empty');", errors: missing('empty') },
    { code: "$el.filter('a>hidden');", output: "$el.filter('a>:hidden');", errors: missing('hidden') },
    {
      code: "$el.not('disabled:visible');",
      output: "$el.not(':disabled:visible');",
      errors: missing('disabled')
    },
    {
      code: "$el.not('disabled, hidden');",
      output: "$el.not(':disabled, :hidden');",
      errors: missing('disabled', 'hidden')
    },
    { code: "$el.filter('even');", output: "$el.filter(':even');", errors: missing('even') },
    { code: "$el.filter('odd');", output: "$el.filter(':odd');", errors: missing('odd') },
    { code: "$el.not('Disabled');", output: "$el.not(':Disabled');", errors: missing('Disabled') },
    { code: "$el.not('HIDDEN');", output: "$el.not(':HIDDEN');", errors: missing('HIDDEN') },
    { code: "$el.not('#a\\\\ b, disabled');", output: null, errors: missing('disabled') },
    { code: "$el.not('a\\\\:b disabled');", output: null, errors: missing('disabled') },
    {
      code: "Cypress.$(rows).filter('hidden');",
      output: "Cypress.$(rows).filter(':hidden');",
      errors: missing('hidden')
    },
    { code: '$el.not("disabled");', output: '$el.not(":disabled");', errors: missing('disabled') },
    { code: '$el.not(`disabled`);', output: '$el.not(`:disabled`);', errors: missing('disabled') },
    { code: '$el.not(`a\ndisabled`);', output: '$el.not(`a\n:disabled`);', errors: missing('disabled') },
    // CRLF is cooked to LF, so the decoded index does not match the source text
    { code: '$el.not(`a\r\ndisabled`);', output: null, errors: missing('disabled') },
    // a second whitespace after a hex escape is a combinator
    { code: "$el.not('#\\\\31  disabled');", output: null, errors: missing('disabled') },
    {
      code: "$el.not('disabled, [title=\"a\\'b\"]');",
      output: null,
      errors: missing('disabled')
    }
  ]
});
