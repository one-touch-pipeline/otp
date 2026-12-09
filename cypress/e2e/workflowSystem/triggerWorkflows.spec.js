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

describe('Check trigger Workflows page', () => {
  'use strict';

  context('when user is an operator', () => {
    beforeEach(() => {
      cy.loginAs('operator');
    });

    it('should search seq tracks by project and seqType and trigger workflow', () => {
      cy.visit('/triggerWorkflows/index');
      cy.intercept('/searchSeqTrack/searchSeqTrackByProjectSeqType*').as('search');
      cy.intercept('/triggerWorkflows/generateWarnings*').as('warnings');
      cy.intercept('/triggerWorkflows/triggerWorkflows*').as('triggerWorkflows');

      cy.fixture('triggerWorkflows.json').then((alignment) => {
        cy.get('select#project').select(alignment[0].project, { force: true });
        cy.get('select#seqTypeProject').select(alignment[0].seqType, { force: true });
        clickSearchButtonAndWait();
        cy.get('#warnAreaAccordion > div').should('not.be.visible'); // reactivate once underlying problem is fixed

        cy.get('table#seqTrackTable').find('tbody tr').should('have.length', 12)
          .each((row) => {
            cy.wrap(row).find('td').eq(1).contains(alignment[0].project);
            cy.wrap(row).find('td').eq(4).contains(alignment[0].seqType);
          });

        cy.get('table#bamTable').find('tbody tr').should('have.length', 6)
          .each((row) => {
            cy.wrap(row).find('td').eq(1).contains(alignment[0].project);
          });

        cy.get('input#ignoreSeqPlatformGroup').uncheck();

        // Configure decider actions - set all to "Create always" (default behavior)
        configureDeciderActions('CREATE_ALWAYS');

        cy.get('button#triggerWorkflowsButton').click();

        cy.wait('@triggerWorkflows').then((interception) => {
          expect(interception.response.statusCode).to.eq(200);
        });

        cy.get('#resultInfo li').should('have.length.at.least', 1);
        cy.get('#resultWarning li').should('have.length', 6)
          .each((row) => {
            cy.wrap(row).contains('recreate').contains('since action is CREATE_ALWAYS');
          });
        cy.get('#resultWorkPackageList li').should('have.length.at.least', 6);
      });
    });

    it('should search seq tracks by pid and seq. type and trigger workflow', () => {
      cy.visit('/triggerWorkflows/index');
      cy.intercept('/searchSeqTrack/searchSeqTrackByPidSeqType*').as('search');
      cy.intercept('/triggerWorkflows/generateWarnings*').as('warnings');
      cy.intercept('/triggerWorkflows/triggerWorkflows*').as('triggerWorkflows');

      cy.fixture('triggerWorkflows.json').then((alignment) => {
        cy.get('a#pid-tab').click();

        cy.get('textarea#pid-selection').clear();
        cy.get('textarea#pid-selection').type(alignment[1].pid.join(';'));
        cy.get('select#seqTypePid').select(alignment[1].seqType, { force: true });
        clickSearchButtonAndWait();

        cy.get('table#seqTrackTable').find('tbody tr').should('have.length', 12)
          .each((row) => {
            cy.wrap(row).find('td').eq(2).should('satisfy', (el) => alignment[1].pid.includes(el[0].innerText));
            cy.wrap(row).find('td').eq(4).contains(alignment[1].seqType);
          });

        cy.get('table#bamTable').find('tbody tr').should('have.length', 6)
          .each((row) => {
            cy.wrap(row).find('td').eq(2).should('satisfy', (el) => alignment[1].pid.includes(el[0].innerText));
          });

        cy.get('input#ignoreSeqPlatformGroup').uncheck();

        // Configure decider actions - set all to "Create always" (default behavior)
        configureDeciderActions('CREATE_ALWAYS');

        cy.get('button#triggerWorkflowsButton').click();

        cy.wait('@triggerWorkflows').then((interception) => {
          expect(interception.response.statusCode).to.eq(200);
        });

        cy.get('#resultInfo li').should('have.length.at.least', 1);
        cy.get('#resultWarning li').should('have.length', 6)
          .each((row) => {
            cy.wrap(row).contains('recreate').contains('since action is CREATE_ALWAYS');
          });
        cy.get('#resultWorkPackageList li').should('have.length.at.least', 6);
      });
    });

    it('should search seq tracks by seqTrack ids and trigger workflow', () => {
      cy.visit('/triggerWorkflows/index');
      cy.intercept('/searchSeqTrack/searchSeqTrackBySeqTrackId*').as('search');
      cy.intercept('/triggerWorkflows/generateWarnings*').as('warnings');
      cy.intercept('/triggerWorkflows/triggerWorkflows*').as('triggerWorkflows');

      cy.fixture('triggerWorkflows.json').then((alignment) => {
        cy.get('a#seqtrack-id-tab').click();

        cy.get('textarea#seqTrackId-selection').clear();
        cy.get('textarea#seqTrackId-selection').type(alignment[2].seqTrackIds.join('\t'));
        clickSearchButtonAndWait();

        cy.get('table#seqTrackTable').find('tbody tr').should('have.length', 2)
          .each((row) => {
            cy.wrap(row).find('td').eq(0).should('satisfy', (el) => alignment[2].seqTrackIds.includes(el[0].innerText));
          });
      });

      cy.get('input#ignoreSeqPlatformGroup').uncheck();

      // Configure decider actions - set all to "Create always" (default behavior)
      configureDeciderActions('CREATE_ALWAYS');

      cy.get('button#triggerWorkflowsButton').click();

      cy.wait('@triggerWorkflows').then((interception) => {
        expect(interception.response.statusCode).to.eq(200);
      });

      cy.get('#warnAreaAccordion > div').should('not.be.visible'); // reactivate once underlying problem is fixed
      cy.get('#resultInfo li').should('have.length.at.least', 1);
      cy.get('#resultWarning li').should('have.length', 2)
        .each((row) => {
          cy.wrap(row).contains('recreate').contains('since action is CREATE_ALWAYS');
        });
      cy.get('#resultWorkPackageList li').should('not.contain', 'none').should('have.length.at.least', 2);
    });

    it('should search seq tracks by ilse number and trigger workflow', () => {
      cy.visit('/triggerWorkflows/index');
      cy.intercept('/searchSeqTrack/searchSeqTrackByIlseNumber*').as('search');
      cy.intercept('/triggerWorkflows/generateWarnings*').as('warnings');
      cy.intercept('/triggerWorkflows/triggerWorkflows*').as('triggerWorkflows');

      cy.fixture('triggerWorkflows.json').then((alignment) => {
        cy.get('a#ilse-tab').click();

        cy.get('textarea#ilse-selection').clear();
        cy.get('textarea#ilse-selection').type(alignment[3].ilseNumbers.join('\t'));
        clickSearchButtonAndWait();

        cy.get('div#seqTrackTable_wrapper').find('tbody tr').each((row) => {
          cy.wrap(row).find('td').eq(7).should('satisfy', (el) => alignment[3].ilseNumbers.includes(el[0].innerText));
        });

        cy.get('input#ignoreSeqPlatformGroup').uncheck();

        // Configure decider actions - set all to "Create always" (default behavior)
        configureDeciderActions('CREATE_ALWAYS');

        cy.get('button#triggerWorkflowsButton').click();

        cy.wait('@triggerWorkflows').then((interception) => {
          expect(interception.response.statusCode).to.eq(200);
        });

        cy.get('#warnAreaAccordion > div').should('not.be.visible');
        cy.get('div.otpWarningToast').should('be.visible').contains('No workflows were started');
        cy.get('#resultInfo li').should('have.length.at.least', 1);
        cy.get('#resultWarning li').should('have.length', 1).should('have.text', 'none');
        cy.get('#resultWorkPackageList li').should('have.length', 1).should('have.text', 'none');
      });
    });

    it('should search seq tracks by multi input and trigger workflows', () => {
      cy.visit('/triggerWorkflows/index');
      cy.intercept('/searchSeqTrack/searchSeqTrackByMultiInput*').as('search');
      cy.intercept('/triggerWorkflows/generateWarnings*').as('warnings');
      cy.intercept('/triggerWorkflows/triggerWorkflows*').as('triggerWorkflows');

      cy.fixture('triggerWorkflows.json').then((alignment) => {
        const fix = alignment[4];
        cy.get('a#multi-input-tab').click();

        cy.get('textarea#multi-input-selection').clear();
        cy.get('textarea#multi-input-selection').type(
          `${fix.pids[0]};${fix.sampleTypes[0]}, ${fix.seqTypes[0]} \t ${fix.seqReadTypes[0]} ,${fix.singleCells[0]} \n`
        );
        cy.get('textarea#multi-input-selection').type(
          `${fix.pids[1]};${fix.sampleTypes[1]}\t ${fix.seqTypes[1]}, ${fix.seqReadTypes[1]} ;${fix.singleCells[1]},\n `
        );
        cy.get('textarea#multi-input-selection').type(
          `${fix.pids[2]},${fix.sampleTypes[2]}, ${fix.seqTypes[2]} ; ${fix.seqReadTypes[2]} ,${fix.singleCells[2]};\n`
        );
        clickSearchButtonAndWait();

        cy.get('#seqTrackTable tbody tr').should('have.length', 6);

        cy.get('table#seqTrackTable').find('tbody tr').each((row) => {
          cy.wrap(row).find('td').eq(2).should('satisfy', (el) => fix.pids.includes(el[0].innerText));
          cy.wrap(row).find('td').eq(3).should('satisfy', (el) => fix.sampleTypes.includes(el[0].innerText));
        });

        cy.get('table#bamTable').find('tbody tr').each((row) => {
          cy.wrap(row).find('td').eq(2).should('satisfy', (el) => fix.pids.includes(el[0].innerText));
          cy.wrap(row).find('td').eq(3).should('satisfy', (el) => fix.sampleTypes.includes(el[0].innerText));
        });

        cy.get('input#ignoreSeqPlatformGroup').uncheck();

        // Configure decider actions - set all to "Create always" (default behavior)
        configureDeciderActions('CREATE_ALWAYS');

        cy.get('button#triggerWorkflowsButton').click();

        cy.wait('@triggerWorkflows').then((interception) => {
          expect(interception.response.statusCode).to.eq(200);
        });

        cy.get('#resultInfo li').should('have.length.at.least', 1);
        cy.get('#resultWarning li').should('have.length', 3)
          .each((row) => {
            cy.wrap(row).contains('recreate').contains('since action is CREATE_ALWAYS');
          });
        cy.get('#resultWorkPackageList li').should('not.contain', 'none').should('have.length.at.least', 1);
      });
    });

    it('should search seq tracks by a multi input of more than 1000 lines', () => {
      const repetitions = 350;
      cy.visit('/triggerWorkflows/index');
      cy.intercept('/searchSeqTrack/searchSeqTrackByMultiInput*').as('search');
      cy.intercept('/triggerWorkflows/generateWarnings*').as('warnings');

      cy.fixture('triggerWorkflows.json').then((alignment) => {
        const fix = alignment[4];
        const lines = fix.pids.map((pid, i) => [
          pid, fix.sampleTypes[i], fix.seqTypes[i], fix.seqReadTypes[i], fix.singleCells[i]
        ].join(' '));
        // repeat the fixture lines, since only they have matching lanes; setting the value directly is
        // much faster than typing it
        const input = Array(repetitions).fill(lines.join('\n')).join('\n');
        expect(input.split('\n')).to.have.length.greaterThan(1000);

        cy.get('a#multi-input-tab').click();
        cy.get('textarea#multi-input-selection').invoke('val', input).trigger('input');
        clickSearchButtonAndWait();

        cy.get('#seqTrackTable tbody tr').should('have.length', 6);
        cy.get('table#seqTrackTable').find('tbody tr').each((row) => {
          cy.wrap(row).find('td').eq(2).should('satisfy', (el) => fix.pids.includes(el[0].innerText));
          cy.wrap(row).find('td').eq(3).should('satisfy', (el) => fix.sampleTypes.includes(el[0].innerText));
        });
      });
    });

    it('should report invalid multi input lines and empty the tables of the previous search', () => {
      cy.visit('/triggerWorkflows/index');
      cy.intercept('/searchSeqTrack/searchSeqTrackByMultiInput*').as('search');
      cy.intercept('/triggerWorkflows/generateWarnings*').as('warnings');

      cy.fixture('triggerWorkflows.json').then((alignment) => {
        const fix = alignment[4];
        const validLine = [fix.pids[0], fix.sampleTypes[0], fix.seqTypes[0], fix.seqReadTypes[0], fix.singleCells[0]]
          .join(' ');

        cy.get('a#multi-input-tab').click();
        cy.get('textarea#multi-input-selection').invoke('val', validLine).trigger('input');
        clickSearchButtonAndWait();
        cy.get('#seqTrackTable tbody td.dataTables_empty').should('not.exist');

        cy.get('textarea#multi-input-selection').invoke('val', `${validLine}\n,,;\n${validLine} extra`)
          .trigger('input');
        cy.get('button#searchSeqTrackButton').click();

        cy.wait('@search').then((interception) => {
          expect(interception.response.statusCode).to.eq(400);
          expect(interception.response.body.message).to.contain('line(s) 2, 3:');
        });

        cy.get('div#seqTrackTable_processing').should('not.be.visible');
        cy.get('button#searchSeqTrackButton').should('be.enabled');
        ['seqTrackTable', 'bamTable', 'analysisTable', 'workflowTable'].forEach((table) => {
          cy.get(`table#${table} tbody td.dataTables_empty`).should('exist');
        });
      });
    });

    it('should search seq tracks by BAM ID and trigger alignment', () => {
      cy.visit('/triggerWorkflows/index');
      cy.intercept('/searchSeqTrack/searchSeqTrackByBamId*').as('search');
      cy.intercept('/triggerWorkflows/generateWarnings*').as('warnings');
      cy.intercept('/triggerWorkflows/triggerWorkflows*').as('triggerWorkflows');

      cy.fixture('triggerWorkflows.json').then((alignment) => {
        cy.get('a#bam-tab').click();

        cy.get('textarea#bam-selection').clear();
        cy.get('textarea#bam-selection').type(alignment[5].bamIds.join('\t'));
        clickSearchButtonAndWait();

        cy.get('div#seqTrackTable_wrapper').find('tbody tr').each((row) => {
          cy.wrap(row).find('td').eq(14).should('satisfy', (el) => alignment[5].bamIds.includes(el[0].innerText));
        });

        cy.get('div#bamTable_wrapper').find('tbody tr').each((row) => {
          cy.wrap(row).find('td').eq(0).should('satisfy', (el) => alignment[5].bamIds.includes(el[0].innerText));
        });

        cy.get('input#ignoreSeqPlatformGroup').uncheck();

        // Configure decider actions - set all to "Create always" (default behavior)
        configureDeciderActions('CREATE_ALWAYS');

        cy.get('button#triggerWorkflowsButton').click();

        cy.wait('@triggerWorkflows').then((interception) => {
          expect(interception.response.statusCode).to.eq(200);
        });

        cy.get('#warnAreaAccordion > div').should('not.be.visible');
        cy.get('#resultInfo li').should('have.length.at.least', 1);
        cy.get('#resultWarning li').should('have.length', 1)
          .each((row) => {
            cy.wrap(row).contains('recreate').contains('since action is CREATE_ALWAYS');
          });
        cy.get('#resultWorkPackageList li').should('not.contain', 'none').should('have.length.at.least', 1);
      });
    });

    it('should test different decider action configurations', () => {
      cy.visit('/triggerWorkflows/index');
      cy.intercept('/searchSeqTrack/searchSeqTrackByProjectSeqType*').as('search');
      cy.intercept('/triggerWorkflows/generateWarnings*').as('warnings');
      cy.intercept('/triggerWorkflows/triggerWorkflows*').as('triggerWorkflows');

      cy.fixture('triggerWorkflows.json').then((alignment) => {
        cy.get('select#project').select(alignment[0].project, { force: true });
        cy.get('select#seqTypeProject').select(alignment[0].seqType, { force: true });
        clickSearchButtonAndWait();

        // Verify decider selection area is visible and functional
        cy.get('#deciderActionSelection').should('be.visible');
        cy.get('#deciderActionSelection select.form-control').should('have.length.greaterThan', 0);

        // Test setting specific decider actions
        cy.get('input#ignoreSeqPlatformGroup').uncheck();

        // Set all deciders to "Skip" to test different behavior
        configureDeciderActions('SKIP');

        cy.get('button#triggerWorkflowsButton').click();

        cy.wait('@triggerWorkflows').then((interception) => {
          expect(interception.response.statusCode).to.eq(200);
        });

        // Verify appropriate response for skipped workflows
        cy.get('#resultInfo li').should('have.length.at.least', 1);
      });
    });

    it('should download and check the seq tracks csv', () => {
      loadTriggerWorkflowsPage();
      cy.get('div#seqTrackTable_wrapper button').contains('Download').click();
      cy.checkDownloadByContentOfFixture('triggerWorkflowsCheckSeqTracks.json');
    });

    it('should show the sequencing type and the eligible analysis IDs of each bam file', () => {
      loadTriggerWorkflowsPage();

      cy.fixture('downloadChecks/triggerWorkflowsCheckBamFiles.json').then((expected) => {
        cy.get('div#bamTable_wrapper div.dataTables_scrollHead thead th').then((headers) => {
          expect([...headers].map((header) => header.innerText.trim())).to.deep.equal(expected.header);
        });

        expected.data.forEach((expectedRow) => {
          cy.get('table#bamTable tbody tr').contains('td:first-child', new RegExp(`^${expectedRow[0]}$`)).parent('tr')
            .find('td').then((cells) => {
              expect([...cells].map((cell) => cell.innerText.trim())).to.deep.equal(expectedRow);
            });
        });
      });
    });

    it('should download and check the bam files csv', () => {
      loadTriggerWorkflowsPage();
      cy.get('div#bamTable_wrapper button').contains('Download').click();
      cy.checkDownloadByContentOfFixture('triggerWorkflowsCheckBamFiles.json');
    });

    it('should show the eligible analyses of the found bam files in one analysis table', () => {
      loadTriggerWorkflowsPage();

      cy.fixture('downloadChecks/triggerWorkflowsCheckAnalyses.json').then((expected) => {
        cy.get('div#analysisTable_wrapper div.dataTables_scrollHead thead th').then((headers) => {
          expect([...headers].map((header) => header.innerText.trim())).to.deep.equal(expected.header);
        });

        cy.get('table#analysisTable tbody tr').should('have.length', expected.data.length);
        expected.data.forEach((expectedRow) => {
          cy.get('table#analysisTable tbody tr')
            .contains('td:nth-child(2)', new RegExp(`^${expectedRow[1]}$`)).parent('tr')
            .find('td').then((cells) => {
              expect([...cells].map((cell) => cell.innerText.trim())).to.deep.equal(expectedRow);
            });
        });
      });
    });

    it('should download and check the analyses csv', () => {
      loadTriggerWorkflowsPage();
      cy.get('div#analysisTable_wrapper button').contains('Download').click();
      cy.checkDownloadByContentOfFixture('triggerWorkflowsCheckAnalyses.json');
    });

    it('should replace the analyses on a new search and clear them on an empty search', () => {
      const WGS_ANALYSIS_IDS = [
        '1248', '1250', '1254', '1257', '1260', '1261', '1264', '1266',
        '1564', '1565', '1568', '1570', '1573', '1574', '1577', '1579'
      ];
      loadTriggerWorkflowsPage();
      cy.get('table#analysisTable tbody tr').should('have.length', 16);

      cy.get('select#seqTypeProject').select('WGS PAIRED bulk', { force: true });
      clickSearchButtonAndWait();
      // the workflows triggered by the tests above add analyses of their own, so only the persisted ones are fixed
      cy.get('table#analysisTable tbody tr').should('have.length.at.least', WGS_ANALYSIS_IDS.length)
        .each((row) => {
          cy.wrap(row).find('td').eq(5).should('have.text', 'WGS PAIRED bulk');
        });
      cy.get('table#analysisTable tbody td:nth-child(2)').then((cells) => {
        const ids = [...cells].map((cell) => cell.innerText.trim());
        expect(ids).to.include.members(WGS_ANALYSIS_IDS);
        ['1226', '1228', '1232', '1235'].forEach((exomeAnalysisId) => {
          expect(ids).not.to.include(exomeAnalysisId);
        });
      });

      cy.get('select#seqTypeProject').select('RNA PAIRED bulk', { force: true });
      clickSearchButtonAndWait();
      cy.get('table#analysisTable tbody td.dataTables_empty').should('exist');
      cy.window().then((win) => {
        expect(win.$('#analysisTable').DataTable().rows().count(), 'downloadable analysis rows').to.equal(0);
      });
    });

    it('should download and check the configured workflows csv', () => {
      loadTriggerWorkflowsPage();
      cy.get('div#workflowTable_wrapper button').contains('Download').click();
      cy.checkDownloadByContentOfFixture('triggerWorkflowsConfiguredWorkflows.json');
    });

    it('should show warnings for missing workflow config when appropriate', () => {
      // the backend should be improved to only return relevant configs EXOME in this case
      const MISSING_CONFIG_COUNT = 1;

      // Ensure the config is deleted before starting the test
      deleteConfig();

      cy.visit('/triggerWorkflows/index');

      cy.intercept('/searchSeqTrack/searchSeqTrackByProjectSeqType*').as('search');
      cy.intercept('/triggerWorkflows/generateWarnings*').as('warnings');

      cy.fixture('triggerWorkflows.json').then((alignment) => {
        cy.get('select#project').select(alignment[0].project, { force: true });
        cy.get('select#seqTypeProject').select(alignment[0].seqTypes, { force: true });
        cy.get('button#searchSeqTrackButton').click();

        cy.wait('@search').then((interception) => {
          expect(interception.response.statusCode).to.eq(302);
        });

        cy.wait('@warnings').then((interception) => {
          expect(interception.response.statusCode).to.eq(200);
        });

        cy.get('div#missingWorkflowConfigWarningsCard button:contains("Missing workflow configuration")')
          .should('be.visible').click();

        cy.get('table#missingWorkflowConfigsWarnings > tbody > tr').should('have.length', MISSING_CONFIG_COUNT)
          .and('contain.text', alignment[6].workflow)
          .and('contain.text', alignment[6].seqType);

        // Add the missing config back so that subsequent tests can run correctly (idempotent)
        addConfig();
      });
    });
  });

  context('when user is normal user', () => {
    beforeEach(() => {
      cy.loginAs('user');
    });

    it('should not be able to visit the page', () => {
      cy.checkAccessDenied('/triggerWorkflows/index');
      cy.checkAccessDenied('/triggerWorkflows/generateWarnings');
      cy.checkAccessDenied('/triggerWorkflows/triggerWorkflows');
      cy.checkAccessDenied('/searchSeqTrack/searchSeqTrackByProjectSeqType');
      cy.checkAccessDenied('/searchSeqTrack/searchSeqTrackByPidSeqType');
      cy.checkAccessDenied('/searchSeqTrack/searchSeqTrackBySeqTrackId');
      cy.checkAccessDenied('/searchSeqTrack/searchSeqTrackByIlseNumber');
      cy.checkAccessDenied('/searchSeqTrack/searchSeqTrackByMultiInput');
    });
  });
});

const clickSearchButtonAndWait = () => {
  'use strict';

  cy.get('button#searchSeqTrackButton').click();

  cy.wait('@search').then((interception) => {
    expect(interception.request.method).to.eq('POST');
    expect(interception.response.statusCode).to.eq(302);
  });

  cy.wait('@warnings').then((interception) => {
    expect(interception.response.statusCode).to.eq(200);
  });

  cy.get('div#seqTrackTable_processing').should('not.be.visible');
};

const loadTriggerWorkflowsPage = () => {
  'use strict';

  cy.clearDownloadsFolder();
  cy.visit('/triggerWorkflows/index');
  cy.intercept('/searchSeqTrack/searchSeqTrackByProjectSeqType*').as('search');
  cy.intercept('/triggerWorkflows/generateWarnings*').as('warnings');

  cy.fixture('triggerWorkflows.json').then((alignment) => {
    cy.get('select#project').select(alignment[0].project, { force: true });
    cy.get('select#seqTypeProject').select('EXOME PAIRED bulk', { force: true });
    clickSearchButtonAndWait();
  });
};

const addConfig = () => {
  'use strict';

  cy.visitProjectPage('/workflowSelection/index', 'ExampleProject');

  cy.intercept('/workflowSelection/saveAlignmentConfiguration?project=ExampleProject').as('saveConfig');

  cy.get('.tab-menu a:contains("Workflow selection")').click();
  cy.get('h2.accordion-header button.accordion-button:contains("Alignment workflows")').click();
  cy.get('table#alignmentTable > tfoot > tr').within(() => {
    cy.fixture('triggerWorkflows.json').then((alignment) => {
      cy.get('td:first-child > select').select(alignment[6].workflow, { force: true });
      cy.get('td:first-child > select').should('have.value', '18');
      cy.get('td:nth-child(2) > select').select(alignment[6].seqType, { force: true });
      cy.get('td:nth-child(2) > select').should('have.value', '71');
      cy.get('td:nth-child(3) > select').select(alignment[6].version, { force: true });
      cy.get('td:nth-child(3) > select').should('have.value', '695');
      cy.get('td:nth-child(4) > select').select(alignment[6].referenceGenome, { force: true });
      cy.get('td:nth-child(4) > select').should('have.value', '914');
      cy.get('td:nth-child(5) > select').select(alignment[6].species, { force: true });
    });
    cy.get('td:nth-child(6) > button').click();
  });

  cy.wait('@saveConfig').then((interception) => {
    expect(interception.response.statusCode).to.eq(200);
  });
};

const deleteConfig = () => {
  'use strict';

  cy.visitProjectPage('/workflowSelection/index', 'ExampleProject');

  cy.intercept('/workflowSelection/deleteConfiguration?project=ExampleProject').as('deleteConfig');

  cy.fixture('triggerWorkflows.json').then((alignment) => {
    cy.get('.tab-menu a:contains("Workflow selection")').click();
    cy.get('h2.accordion-header button.accordion-button:contains("Alignment workflows")').click();
    cy.get(`table#alignmentTable > tbody > tr > td:first-child:contains("${alignment[6].workflow}")`)
      .parent().find(`td:nth-child(2):contains("${alignment[6].seqType}")`)
      .parent().find('td > button.remove-config-btn').should('exist').click();
  });

  cy.wait('@deleteConfig').then((interception) => {
    expect(interception.response.statusCode).to.eq(200);
  });
};

const configureDeciderActions = (action) => {
  'use strict';

  // Map action names to their corresponding IDs based on DeciderCreateWorkflowAction enum
  const actionIdMap = {
    'CREATE_MISSING': '1',
    'CREATE_MISSING_AND_NEWER': '2',
    'CREATE_ALWAYS': '3',
    'SKIP': '4'
  };

  const actionId = actionIdMap[action] || '1'; // Default to CREATE_MISSING

  // Set all decider actions to the specified value
  cy.get('#deciderActionSelection select.form-control').each(($select, index) => {
    if (index === 0) {
      cy.wrap($select).select('4', { force: true });
    } else {
      cy.wrap($select).select(actionId, { force: true });
    }
  });
};
