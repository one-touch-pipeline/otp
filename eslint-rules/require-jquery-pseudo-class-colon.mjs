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

const pseudoClasses = new Set([
  'disabled', 'enabled', 'checked', 'selected', 'visible', 'hidden', 'focus', 'empty', 'first', 'last',
  'even', 'odd'
]);

const methods = new Set(['not', 'filter', 'is', 'find', 'children']);

// Returns the property name of a member expression, also for computed string literals like `obj['name']`.
function propertyName(member) {
  if (!member.computed) {
    return member.property.name;
  }
  return member.property.type === 'Literal' ? member.property.value : undefined;
}

// Lodash uses strings as property shorthands, e.g. `Cypress._(rows).filter('hidden')`
function isLodashChain(node) {
  let current = node;
  while (current) {
    if (current.type === 'Identifier') {
      return current.name === '_';
    }
    if (current.type === 'MemberExpression') {
      if (['_', 'chain'].includes(propertyName(current))) {
        return true;
      }
      current = current.object;
    } else if (current.type === 'CallExpression') {
      current = current.callee;
    } else {
      return false;
    }
  }
  return false;
}

// The selector is exact if its decoded value has the same offsets as the source text.
// Only then the fix can insert the colon at the decoded index.
function selectorOf(node, sourceCode) {
  if (node?.type === 'Literal' && typeof node.value === 'string') {
    return { value: node.value, exact: node.raw.slice(1, -1) === node.value };
  }
  if (node?.type === 'TemplateLiteral' && node.expressions.length === 0) {
    const { cooked } = node.quasis[0].value;
    return { value: cooked, exact: sourceCode.getText(node).slice(1, -1) === cooked };
  }
  return null;
}

// A CSS escape is a backslash with one character, or with up to six hex digits and one optional whitespace.
const cssEscape = String.raw`\\(?:[0-9A-Fa-f]{1,6}(?:\r\n|[ \t\r\n\f])?|[^])`;
const escapeAtStart = new RegExp(`^${cssEscape}`);
const nameAtStart = new RegExp(`^[A-Za-z](?:[\\w-]|${cssEscape})*`);

// Returns the element names at the start of each compound selector that are pseudo class names.
// Text inside quotes, parentheses and brackets and escaped characters are skipped.
function bareNames(selector) {
  const found = [];
  let depth = 0;
  let quote = null;
  let atStart = true;
  for (let index = 0; index < selector.length; index += 1) {
    const char = selector[index];
    if (quote) {
      if (char === '\\') {
        index += 1;
      } else if (char === quote) {
        quote = null;
      }
    } else if (char === '\\') {
      index += (escapeAtStart.exec(selector.slice(index))?.[0].length ?? 2) - 1;
      atStart = false;
    } else if (char === '"' || char === "'") {
      quote = char;
      atStart = false;
    } else if (char === '(' || char === '[') {
      depth += 1;
      atStart = false;
    } else if (char === ')' || char === ']') {
      depth = Math.max(0, depth - 1);
    } else if (depth === 0 && /[\s,>+~]/.test(char)) {
      atStart = true;
    } else if (depth === 0 && atStart) {
      atStart = false;
      const name = nameAtStart.exec(selector.slice(index))?.[0];
      if (name) {
        if (pseudoClasses.has(name.toLowerCase())) {
          found.push({ index, name });
        }
        index += name.length - 1;
      }
    }
  }
  return found;
}

export default {
  meta: {
    type: 'problem',
    docs: {
      description: 'Require the colon of jQuery pseudo classes in Cypress selector filters'
    },
    fixable: 'code',
    schema: [],
    messages: {
      missingColon: "Use ':{{name}}' instead of '{{name}}', without the colon it selects <{{name}}> elements."
    }
  },
  create(context) {
    const sourceCode = context.sourceCode;
    return {
      CallExpression(node) {
        const callee = node.callee;
        if (callee.type !== 'MemberExpression') {
          return;
        }
        const method = propertyName(callee);
        const argument = node.arguments[0];
        const selector = methods.has(method) && !isLodashChain(callee.object) ? selectorOf(argument, sourceCode) : null;
        if (!selector) {
          return;
        }
        for (const { index, name } of bareNames(selector.value)) {
          const start = argument.range[0] + 1 + index;
          context.report({
            node: argument,
            loc: selector.exact ? {
              start: sourceCode.getLocFromIndex(start),
              end: sourceCode.getLocFromIndex(start + name.length)
            } : argument.loc,
            messageId: 'missingColon',
            data: { name },
            fix: selector.exact ? fixer => fixer.insertTextBeforeRange([start, start], ':') : null
          });
        }
      }
    };
  }
};
