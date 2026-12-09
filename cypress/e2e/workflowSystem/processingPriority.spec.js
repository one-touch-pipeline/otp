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

import { uniqueName, uniqueNumber } from '../../support/uniqueValues';

describe('Check processing priority page', () => {
  'use strict';

  const uniqueText = uniqueName('pp-');
  const uniquePriority = Number(uniqueNumber(3));
  const uniquePriorityString = uniquePriority.toString();

  context('when user is an operator', () => {
    beforeEach(() => {
      cy.loginAs('operator');
      cy.intercept('/processingPriority/index*').as('index');
      cy.visit('/processingPriority/index');
      cy.wait('@index').then((interception) => {
        expect(interception.response.statusCode).to.eq(200);
      });
    });

    it('should display the processing priority page', () => {
      cy.get('h3').should('have.text', 'Processing Priority');
      cy.get('button.btn').contains('Create').should('exist');
      cy.get('table tbody').should('exist').should('not.be.empty');

      cy.get('button#edit-row').should('exist');
      cy.get('button#delete-row').should('exist');
    });

    it('should create a processing priority', () => {
      cy.get('button.btn').contains('Create').click();

      cy.get('button.btn-primary').contains('Save').should('exist');
      cy.get('button.btn-secondary').contains('Cancel').should('exist');
      cy.intercept('/ProcessingPriority/save*').as('createProcessingPriority');

      cy.get('input#pp-name').clear();
      cy.get('input#pp-name').type(`prio ${uniqueText}`, { force: true });
      cy.get('input#pp-priority').clear();
      cy.get('input#pp-priority').type(uniquePriorityString, { force: true });
      cy.get('input#pp-allowedParallelWorkflowRuns').clear();
      cy.get('input#pp-allowedParallelWorkflowRuns').type('2', { force: true });
      cy.get('input#pp-queue').clear();
      cy.get('input#pp-queue').type(`queue ${uniqueText}`, { force: true });
      cy.get('input#pp-roddyConfigSuffix').clear();
      cy.get('input#pp-roddyConfigSuffix').type(`suffix ${uniqueText}`, { force: true });
      cy.get('input#pp-errorMailPrefix').clear();
      cy.get('input#pp-errorMailPrefix').type(`mail ${uniqueText}`, { force: true });
      cy.get('button#bt-save').click();
      cy.wait('@createProcessingPriority')
        .then((interception) => {
          expect(interception.response.statusCode).to.eq(200);
        });
      cy.get('.otpSuccessToast').should('exist')
        .and('contain.text', `Processing Priority prio ${uniqueText} has been saved.`);
      cy.get('table tbody tr td:nth-child(1)').contains(`prio ${uniqueText}`).siblings()
        .should('contain.text', uniquePriorityString)
        .should('contain.text', '2')
        .should('contain.text', `queue ${uniqueText}`)
        .should('contain.text', `suffix ${uniqueText}`)
        .should('contain.text', `mail ${uniqueText}`);
    });

    it('should update a processing priority', () => {
      cy.get('table tbody tr td:nth-child(1)').contains(`prio ${uniqueText}`).siblings().last()
        .find('button#edit-row')
        .click();
      cy.get('button.btn-primary').contains('Save').should('exist');
      cy.get('button.btn-secondary').contains('Cancel').should('exist');
      // the modal will get focused on at the end of its fade-in, which can swallow typed characters, so the
      // values are cleared and typed again until they are complete
      cy.checkedTyping(() => cy.get('input#pp-name'), `prio2 ${uniqueText}`);
      cy.checkedTyping(() => cy.get('input#pp-priority'), (uniquePriority + 1).toString());
      cy.checkedTyping(() => cy.get('input#pp-allowedParallelWorkflowRuns'), '4');
      cy.checkedTyping(() => cy.get('input#pp-queue'), `queue2 ${uniqueText}`);
      cy.checkedTyping(() => cy.get('input#pp-roddyConfigSuffix'), `suffix2 ${uniqueText}`);
      cy.checkedTyping(() => cy.get('input#pp-errorMailPrefix'), `mail2 ${uniqueText}`);
      cy.get('button#bt-save').click();

      cy.get('.otpSuccessToast').should('exist')
        .and('contain.text', `Processing Priority prio2 ${uniqueText} has been saved.`);
      cy.get('table tbody tr td:nth-child(1)')
        .should('not.contains.text', `prio ${uniqueText}`);
      cy.get('table tbody tr td:nth-child(1)')
        .contains(`prio2 ${uniqueText}`).siblings()
        .should('contain.text', (uniquePriority + 1).toString())
        .should('contain.text', '4')
        .should('contain.text', `queue2 ${uniqueText}`)
        .should('contain.text', `suffix2 ${uniqueText}`)
        .should('contain.text', `mail2 ${uniqueText}`);
    });

    it('should not be able to create a processing priority with invalid inputs', () => {
      cy.get('button.btn').contains('Create').click();
      // the save button starts disabled, so it is enabled with valid inputs first
      cy.get('input#pp-name').clear();
      cy.get('input#pp-name').type(`prio3 ${uniqueText}`, { force: true });
      cy.get('input#pp-priority').clear();
      cy.get('input#pp-priority').type((uniquePriority + 1000).toString());
      cy.get('input#pp-allowedParallelWorkflowRuns').clear();
      cy.get('input#pp-allowedParallelWorkflowRuns').type('2', { force: true });
      cy.get('input#pp-queue').clear();
      cy.get('input#pp-queue').type('queue', { force: true });
      cy.get('input#pp-roddyConfigSuffix').clear();
      cy.get('input#pp-roddyConfigSuffix').type('suffix', { force: true });
      cy.get('input#pp-errorMailPrefix').clear();
      cy.get('input#pp-errorMailPrefix').type('mail', { force: true });
      cy.get('button#bt-save').should('not.be.disabled');

      // the name of an existing processing priority is invalid
      cy.checkedTyping(() => cy.get('input#pp-name'), `prio2 ${uniqueText}`);
      cy.get('button#bt-save').should('be.disabled');
    });

    it('should delete a processing priority', () => {
      cy.get('table tbody tr td:nth-child(1)').contains(`prio2 ${uniqueText}`).siblings().last()
        .find('button#delete-row')
        .click();
      cy.get('button#bt-delete').click();
      cy.get('.otpSuccessToast').should('exist')
        .and('contain.text', `Processing Priority prio2 ${uniqueText} has been deleted.`);
      cy.get('table tbody tr td:nth-child(1)')
        .should('not.contains.text', `prio2 ${uniqueText}`);
    });
  });

  context('when user is normal user', () => {
    beforeEach(() => {
      cy.loginAs('user');
    });

    it('should not be able to visit the page', () => {
      cy.checkAccessDenied('/processingPriority/index', 403);
    });
  });
});
