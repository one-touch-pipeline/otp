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

const blockKinds = {
  it: 'test',
  specify: 'test',
  describe: 'suite',
  context: 'suite',
  before: 'hook',
  beforeEach: 'hook',
  after: 'hook',
  afterEach: 'hook'
};

const functionTypes = ['ArrowFunctionExpression', 'FunctionExpression', 'FunctionDeclaration'];
const isFunction = node => functionTypes.includes(node?.type);

function blockOf(call) {
  const callee = call.callee;
  let name = null;
  if (callee.type === 'Identifier') {
    name = callee.name;
  } else if (callee.type === 'MemberExpression' && !callee.computed && callee.object.type === 'Identifier' &&
      ['skip', 'only'].includes(callee.property.name)) {
    name = callee.object.name;
  }
  const kind = Object.hasOwn(blockKinds, name ?? '') ? blockKinds[name] : null;
  const callback = kind ? call.arguments.findLast(isFunction) : null;
  return callback ? { kind, name, call, callback } : null;
}

function isCyCall(call, method) {
  const callee = call.callee;
  return callee.type === 'MemberExpression' && !callee.computed && callee.object.type === 'Identifier' &&
    callee.object.name === 'cy' && callee.property.name === method;
}

function stringValue(node) {
  return node?.type === 'Literal' && typeof node.value === 'string' ? node.value : null;
}

function waitAlias(value) {
  return value?.startsWith('@') ? value.slice(1).replace(/\.(all|\d+)$/, '') : null;
}

function enclosingFunction(node) {
  let current = node.parent;
  while (current && !isFunction(current)) {
    current = current.parent;
  }
  return current;
}

function helperVariableNode(fn) {
  if (fn.type === 'FunctionDeclaration' && fn.id) {
    return fn;
  }
  return fn.parent?.type === 'VariableDeclarator' && fn.parent.init === fn && fn.parent.id.type === 'Identifier' ?
    fn.parent : null;
}

export default {
  meta: {
    type: 'problem',
    docs: {
      description: 'Require every Cypress intercept alias to be awaited in the test that registers it'
    },
    schema: [],
    messages: {
      missingWait: "Wait for the intercept alias '@{{ alias }}' in the same test: " +
        "cy.wait('@{{ alias }}') or cy.get('@{{ alias }}.all').",
      missingHookAliasWait: "This test does not wait for the intercept alias '@{{ alias }}' registered in the hook " +
        'in line {{ line }}: wait for it in the test or register it only in the tests that send the request.'
    }
  },
  create(context) {
    const sourceCode = context.sourceCode;
    const calls = [];
    const blocks = new Map();
    const waitCache = new Map();

    function containerOf(node) {
      let fn = enclosingFunction(node);
      while (fn) {
        const block = fn.parent?.type === 'CallExpression' ? blocks.get(fn.parent) : null;
        if (block?.callback === fn) {
          return { type: block.kind, block, fn };
        }
        if (helperVariableNode(fn)) {
          return { type: 'helper', fn };
        }
        fn = enclosingFunction(fn);
      }
      return { type: 'program' };
    }

    // the function an identifier refers to, e.g. the callee of `waitForX()` or the argument of `.then(waitForX)`
    function resolveFunction(identifier) {
      if (identifier?.type !== 'Identifier') {
        return null;
      }
      let scope = sourceCode.getScope(identifier);
      while (scope) {
        const variable = scope.set.get(identifier.name);
        if (variable) {
          const definition = variable.defs[0];
          if (definition?.type === 'FunctionName') {
            return definition.node;
          }
          return definition?.type === 'Variable' && isFunction(definition.node.init) ? definition.node.init : null;
        }
        scope = scope.upper;
      }
      return null;
    }

    function waitedAliases(root, inProgress = new Set()) {
      if (waitCache.has(root)) {
        return waitCache.get(root);
      }
      if (inProgress.has(root)) {
        return new Set();
      }
      inProgress.add(root);
      const aliases = new Set();
      const pending = [root];
      while (pending.length) {
        const node = pending.pop();
        // a helper definition only waits where it is used, which collectWaits follows
        if (node !== root && isFunction(node) && helperVariableNode(node)) {
          continue;
        }
        if (node.type === 'CallExpression') {
          collectWaits(node, aliases, inProgress);
        }
        for (const key of sourceCode.visitorKeys[node.type] ?? []) {
          const children = Array.isArray(node[key]) ? node[key] : [node[key]];
          pending.push(...children.filter(Boolean));
        }
      }
      inProgress.delete(root);
      if (isFunction(root) && inProgress.size === 0) {
        waitCache.set(root, aliases);
      }
      return aliases;
    }

    function collectWaits(call, aliases, inProgress) {
      if (isCyCall(call, 'wait')) {
        const argument = call.arguments[0];
        const values = argument?.type === 'ArrayExpression' ? argument.elements : [argument];
        values.map(stringValue).map(waitAlias).filter(Boolean).forEach(alias => aliases.add(alias));
      } else if (isCyCall(call, 'get')) {
        const value = stringValue(call.arguments[0]);
        if (value?.startsWith('@') && value.endsWith('.all')) {
          aliases.add(value.slice(1, -'.all'.length));
        }
      } else if (call.callee.type === 'MemberExpression' && !call.callee.computed &&
          call.callee.property.name === 'forEach' && call.callee.object.type === 'ArrayExpression') {
        const callback = call.arguments[0];
        const parameter = isFunction(callback) ? callback.params[0] : null;
        if (parameter?.type === 'Identifier' && waitsForParameter(callback, parameter.name)) {
          call.callee.object.elements.map(stringValue).map(waitAlias).filter(Boolean)
            .forEach(alias => aliases.add(alias));
        }
      } else {
        [call.callee, ...call.arguments].map(resolveFunction).filter(Boolean)
          .forEach(helper => waitedAliases(helper, inProgress).forEach(alias => aliases.add(alias)));
      }
    }

    function waitsForParameter(callback, name) {
      const pending = [callback.body];
      while (pending.length) {
        const node = pending.pop();
        if (node.type === 'CallExpression' && isCyCall(node, 'wait') &&
            node.arguments[0]?.type === 'Identifier' && node.arguments[0].name === name) {
          return true;
        }
        for (const key of sourceCode.visitorKeys[node.type] ?? []) {
          const children = Array.isArray(node[key]) ? node[key] : [node[key]];
          pending.push(...children.filter(Boolean));
        }
      }
      return false;
    }

    function suiteOf(call) {
      const container = containerOf(call);
      return container.type === 'suite' ? container.block : null;
    }

    function testsIn(suite) {
      return [...blocks.values()].filter(block => block.kind === 'test' && isInside(block.call, suite));
    }

    function isInside(node, suite) {
      return !suite || (node.range[0] >= suite.callback.range[0] && node.range[1] <= suite.callback.range[1]);
    }

    // tests of the hook's suite that neither wait themselves nor through a beforeEach/afterEach between
    function testsMissingHookAlias(hook, alias) {
      const hookSuite = suiteOf(hook.call);
      return testsIn(hookSuite).filter((test) => {
        if (waitedAliases(test.callback).has(alias)) {
          return false;
        }
        for (let suite = suiteOf(test.call); ; suite = suiteOf(suite.call)) {
          const waitingHook = [...blocks.values()].some(block => block.kind === 'hook' && block !== hook &&
            ['beforeEach', 'afterEach'].includes(block.name) && suiteOf(block.call) === suite &&
            waitedAliases(block.callback).has(alias));
          if (waitingHook) {
            return false;
          }
          if (suite === hookSuite || !suite) {
            return true;
          }
        }
      });
    }

    function helperCallsWait(fn, alias, visited = new Set()) {
      if (visited.has(fn)) {
        return true;
      }
      visited.add(fn);
      const declaration = helperVariableNode(fn);
      const variable = sourceCode.getDeclaredVariables(declaration)
        .find(candidate => candidate.name === (declaration.id?.name));
      // every read is a usage: a direct call as well as passing the helper as a callback, e.g. `.then(register)`
      const usages = (variable?.references ?? []).filter(reference => reference.isRead());
      return usages.every(reference => containerWaits(containerOf(reference.identifier), alias, visited));
    }

    function containerWaits(container, alias, visited) {
      if (container.type === 'program' || container.type === 'suite') {
        return true;
      }
      if (waitedAliases(container.fn).has(alias)) {
        return true;
      }
      if (container.type === 'helper') {
        return helperCallsWait(container.fn, alias, visited);
      }
      if (container.type === 'hook' && ['before', 'beforeEach'].includes(container.block.name)) {
        return testsMissingHookAlias(container.block, alias).length === 0;
      }
      return false;
    }

    return {
      CallExpression(node) {
        calls.push(node);
        const block = blockOf(node);
        if (block) {
          blocks.set(node, block);
        }
      },
      'Program:exit'() {
        for (const call of calls) {
          const callee = call.callee;
          if (callee.type !== 'MemberExpression' || callee.computed || callee.property.name !== 'as' ||
              callee.object.type !== 'CallExpression' || !isCyCall(callee.object, 'intercept')) {
            continue;
          }
          const alias = stringValue(call.arguments[0]);
          if (!alias) {
            continue;
          }
          const container = containerOf(call);
          if (container.type === 'hook' && ['before', 'beforeEach'].includes(container.block.name) &&
              !waitedAliases(container.fn).has(alias)) {
            for (const test of testsMissingHookAlias(container.block, alias)) {
              context.report({
                node: test.call.callee,
                messageId: 'missingHookAliasWait',
                data: { alias, line: call.loc.start.line }
              });
            }
          } else if (!containerWaits(container, alias, new Set())) {
            context.report({ node: callee.property, messageId: 'missingWait', data: { alias } });
          }
        }
      }
    };
  }
};
