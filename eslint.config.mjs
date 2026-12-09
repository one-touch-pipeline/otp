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

import js from "@eslint/js";
import eslintComments from "@eslint-community/eslint-plugin-eslint-comments/configs";
import pluginCypress from "eslint-plugin-cypress";
import globals from "globals";

import noLocalDateGetters from "./eslint-rules/no-local-date-getters.mjs";
import requireCodeInComments from "./eslint-rules/require-code-in-comments.mjs";
import requireCypressResponseStatus from "./eslint-rules/require-cypress-response-status.mjs";
import requireInterceptAliasWait from "./eslint-rules/require-intercept-alias-wait.mjs";
import requireJqueryPseudoClassColon from "./eslint-rules/require-jquery-pseudo-class-colon.mjs";

export default [
  js.configs.recommended,
  eslintComments.recommended,
  {
    rules: {
      // every eslint directive comment has to state why it is needed: `// eslint-disable-next-line rule -- reason`,
      // an `eslint-enable` only closes a described `eslint-disable` and needs no own reason
      '@eslint-community/eslint-comments/require-description': ['error', { ignore: ['eslint-enable'] }]
    }
  },
  {
    files: ["**/*.{js,mjs,cjs}"],
    plugins: {
      local: {
        rules: {
          "no-local-date-getters": noLocalDateGetters,
          "require-code-in-comments": requireCodeInComments,
          "require-cypress-response-status": requireCypressResponseStatus,
          "require-intercept-alias-wait": requireInterceptAliasWait,
          "require-jquery-pseudo-class-colon": requireJqueryPseudoClassColon
        }
      }
    },
    languageOptions: {
      ecmaVersion: 2020,
      sourceType: "module",
      globals: {
        ...globals.browser,
        $: "readonly",
        Chart: "readonly",
        ChartDataLabels: "readonly",
        DataTable: "readonly",
        bootstrap: "readonly",
        WorkflowEdit: "readonly"
      }
    },
    rules: {
      'function-paren-newline': ['error', 'multiline-arguments'],
      'operator-linebreak': ['error', 'after'],
      'max-len': [
        'error',
        {
          comments: 120,
          code: 120
        }
      ],
      'comma-dangle': ['error', 'never'],
      'no-plusplus': ['error', { allowForLoopAfterthoughts: true }],
      'func-names': 'off',
      'no-use-before-define': 'off',
      strict: 'off',
      'no-console': 'error',
      'local/require-code-in-comments': 'error'
    }
  },
  {
    files: ["**/pages/workflowRunDetails/**/*.js", "**/pages/workflowRunList/index.js"],
    languageOptions: {
      globals: {
        statusToClassName: "readonly",
        button: "readonly"
      }
    }
  },
  {
    files: ["cypress.config.js"],
    languageOptions: {
      sourceType: "commonjs",
      globals: {
        ...globals.node
      }
    }
  },
  // For Cypress tests: the recommended config of eslint-plugin-cypress adds the browser, mocha and Cypress globals
  // (`cy`, `Cypress`, `expect`, ...) and rules against flaky patterns
  {
    ...pluginCypress.configs.recommended,
    files: ["cypress/e2e/**/*.js", "cypress/support/**/*.js"]
  },
  {
    files: ["cypress/e2e/**/*.js", "cypress/support/**/*.js"],
    rules: {
      // `cypress/no-force` stays off, `{ force: true }` is needed for the select2 elements
      'cypress/no-chained-get': 'error',
      'cypress/no-debug': 'error',
      'cypress/no-pause': 'error',
      'local/no-local-date-getters': 'error',
      'local/require-cypress-response-status': 'error',
      'local/require-jquery-pseudo-class-colon': 'error',
      // short random values are neither unique nor distinguishable from existing data
      'no-restricted-properties': [
        'error',
        {
          property: 'random',
          message: 'Use uniqueNumber or uniqueName from cypress/support/uniqueValues.js instead.'
        }
      ],
      // test titles and selectors are single string literals that cannot be wrapped, everything
      // around them stays within the limit
      'max-len': [
        'error',
        {
          comments: 120,
          code: 120,
          ignoreStrings: true,
          ignoreTemplateLiterals: true
        }
      ]
    }
  },
  {
    // aliases of custom commands in support files are awaited by other commands
    files: ["cypress/e2e/**/*.js"],
    rules: {
      'local/require-intercept-alias-wait': 'error'
    }
  }
];
