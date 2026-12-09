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

describe('check the cy.env overwrite', () => {
  'use strict';

  let envLogs;

  beforeEach(() => {
    envLogs = [];
    cy.on('log:added', (attributes) => {
      if (attributes.name === 'env') {
        envLogs.push(attributes);
      }
    });
  });

  it('should use the defaultCommandTimeout when no timeout is given', () => {
    cy.env(['user_password']).then((env) => {
      // only check the type, the value is a secret
      expect(typeof env['user_password']).to.eq('string');
      expect(envLogs.map((log) => log.timeout)).to.deep.eq([Cypress.config('defaultCommandTimeout')]);
    });
  });

  it('should keep an explicitly given timeout', () => {
    cy.env(['user_password'], { timeout: 12345 }).then(() => {
      expect(envLogs.map((log) => log.timeout)).to.deep.eq([12345]);
    });
  });

  it('should pass other options through', () => {
    cy.env(['user_password'], { log: false }).then(() => {
      expect(envLogs.filter((log) => !log.hidden)).to.have.length(0);
    });
  });
});
