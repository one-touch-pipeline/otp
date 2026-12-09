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

const localMethods = [
  'getFullYear', 'getMonth', 'getDate', 'getDay', 'getHours', 'getMinutes', 'getSeconds',
  'setFullYear', 'setMonth', 'setDate', 'setHours', 'setMinutes', 'setSeconds'
];

const utcMethods = Object.fromEntries(localMethods.map(method => [method, method.replace(/^(get|set)/, '$1UTC')]));

function methodName(callee) {
  if (!callee.computed) {
    return callee.property.type === 'Identifier' ? callee.property.name : null;
  }
  return callee.property.type === 'Literal' && typeof callee.property.value === 'string' ? callee.property.value : null;
}

export default {
  meta: {
    type: 'problem',
    docs: {
      description: 'Disallow local-time Date getters and setters in Cypress code'
    },
    hasSuggestions: true,
    schema: [],
    messages: {
      useUtc: 'Use `{{ utcMethod }}` instead of `{{ method }}`: the server builds dates in UTC, ' +
        'local time differs around midnight.',
      replaceWithUtc: 'Replace `{{ method }}` with `{{ utcMethod }}`.'
    }
  },
  create(context) {
    return {
      CallExpression(node) {
        const callee = node.callee;
        if (callee.type !== 'MemberExpression') {
          return;
        }
        const method = methodName(callee);
        if (!method || !Object.hasOwn(utcMethods, method)) {
          return;
        }
        const data = { method, utcMethod: utcMethods[method] };
        const property = callee.property;
        const replacement = callee.computed ? `${property.raw[0]}${data.utcMethod}${property.raw[0]}` : data.utcMethod;
        context.report({
          node: property,
          messageId: 'useUtc',
          data,
          suggest: [{
            messageId: 'replaceWithUtc',
            data,
            fix: fixer => fixer.replaceText(property, replacement)
          }]
        });
      }
    };
  }
};
