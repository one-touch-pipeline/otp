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

/* global require -- the support file is bundled by Cypress, which provides require */

const path = require('path');

const login = (username, password) => {
  'use strict';

  cy.session(username, () => {
    cy.clearCookies();
    cy.setCookie('CY_LOGIN_TIME', new Date().toString());

    // Login via endpoint
    cy.request({
      method: 'POST',
      url: '/authenticate',
      form: true,
      body: {
        username,
        password
      },
      followRedirect: false
    }).then((response) => {
      expect(response.status).to.eq(302);
      cy.getCookie('JSESSIONID').should('exist');
    });

    // Accept the privacy policy
    cy.request({
      method: 'POST',
      url: '/privacyPolicy/accept',
      form: true,
      body: {
        redirect: '',
        accept: 'on'
      },
      followRedirect: false
    }).its('status').should('eq', 302);
  }, {
    validate: validateSession,
    cacheAcrossSpecs: false
  });
};

/**
 * `cy.env` does not use the `defaultCommandTimeout` but a fixed 4s, which a short stall of the CI runner exceeds
 * (otp-3083). Use the `defaultCommandTimeout` unless a timeout is given explicitly.
 */
Cypress.Commands.overwrite('env', (originalFn, keys, options) => {
  'use strict';

  return originalFn(keys, { ...options, timeout: options?.timeout ?? Cypress.config('defaultCommandTimeout') });
});

/** Logging in as user, departmentHead, operator, departmentDeputy */
Cypress.Commands.add('loginAs', (type) => {
  'use strict';

  const username = Cypress.expose(`${type}_username`);

  cy.env([`${type}_password`]).then((env) => {
    login(username, env[`${type}_password`]);
  });
});

Cypress.Commands.add('logout', () => {
  'use strict';

  cy.visit('/logout');
});

/**
 * Reset-first PAGE (spec-file) level database isolation.
 *
 * Opens a fresh server-side database transaction for the whole spec file, first discarding any transaction a previous
 * spec left open (so a crashed spec is reconciled here rather than in an after hook). Everything the spec writes stays
 * uncommitted and is discarded when the next spec resets. Called once per spec file from support/index.js.
 *
 * Backed by the feature-flagged OTP endpoint POST /testing/beginPage, only active when
 * `otp.testing.endpoints.enabled=true`. When the flag is off the endpoint returns 403; the command then logs a warning
 * and does nothing, so the suite still runs (just without database isolation) on instances without the flag.
 */
Cypress.Commands.add('beginPage', () => {
  'use strict';

  cy.request({
    method: 'POST',
    url: '/testing/beginPage',
    failOnStatusCode: false
  }).then((response) => {
    if (response.status === 403) {
      // feature flag off -> isolation intentionally not active; run without it (no transaction opened)
      cy.log('Database test isolation is disabled (403). Set otp.testing.endpoints.enabled=true to enable it.');
      return;
    }
    // any other non-200 is a real endpoint failure -> fail the spec instead of running silently without isolation
    expect(response.status, 'POST /testing/beginPage').to.eq(200);
  });
});

/**
 * Reset-first TEST level database isolation, on top of the page transaction opened by `cy.beginPage()`.
 *
 * Resets to a single per-test savepoint so each test starts from the same page-seed state. Call it in a beforeEach:
 *
 *   ```
 *   beforeEach(() => cy.beginTest());
 *   ```
 *
 * NOTE: opt-in per spec, NOT wired globally. Most specs are ordered create -> edit -> delete chains whose later tests
 * rely on state from earlier tests and must NOT be reset between tests. Only add this to a spec that is genuinely
 * independent test-by-test.
 */
Cypress.Commands.add('beginTest', () => {
  'use strict';

  cy.request({
    method: 'POST',
    url: '/testing/beginTest',
    failOnStatusCode: false
  }).then((response) => {
    if (response.status === 403) {
      // feature flag off -> isolation intentionally not active
      cy.log('Database test isolation is disabled (403). Set otp.testing.endpoints.enabled=true to enable it.');
      return;
    }
    expect(response.status, 'POST /testing/beginTest').to.eq(200);
  });
});

let checkedHrefList = [];
const excludedLinks = [];


Cypress.Commands.add('checkAllAnkerElements', (initial = true) => {
  if (initial) {
    checkedHrefList = [];
  }
  const ankerElementWithHref = 'a[href]:not([href=""])';
  if (Cypress.$(ankerElementWithHref).length === 0) {
    return;
  }
  cy.get(ankerElementWithHref)
    .each(($a) => {
      const href = $a.prop('href');
      const short = href.split('?')[0];
      const { baseUrl } = Cypress.config();
      if (href.includes(baseUrl) && !checkedHrefList.includes(short) && !excludedLinks.includes(short)) {
        checkedHrefList.push(short);
        cy.log(`Try http request for ${href} and visit browser page.`);
        cy.request(href)
          .then((response) => {
            if (response.headers['content-type'].includes('html')) {
              cy.visit(href);
            }
          });
        cy.checkAllAnkerElements(false);
      }
    });
});

Cypress.Commands.add('checkPage', (url) => {
  'use strict';

  if (url) {
    cy.url().should('contain', url).then((currentUrl) => {
      cy.request(currentUrl).its('status').should('equal', 200);
    });
  } else {
    cy.url().then((currentUrl) => {
      cy.request(currentUrl).its('status').should('equal', 200);
    });
  }
});

/**
 * Reset before every test, so a test that announces a download without checking it cannot make the
 * next test wait for a request that never comes.
 */
const DOWNLOAD_REQUEST_ALIAS = 'otpDownloadRequest';
let downloadRequestIsWatched = false;

beforeEach(() => {
  downloadRequestIsWatched = false;
});

/**
 * Announces a download that is fetched from the server, so that the following download check fails
 * with the status code instead of waiting for a file that a failed request never wrote.
 *
 * `cy.intercept` has to be registered before the request happens, and a custom command only runs once
 * the queue reaches it, so the download check itself is too late to do this. Call this command
 * before the click that starts the download:
 *
 *   ```
 *   cy.watchDownloadRequest('/sequence/exportAll*');
 *   cy.get('...').click();
 *   cy.checkDownloadByContentOfFixture('sequence.json', '');
 *   ```
 *
 * The CSV buttons of the DataTables build their file in the browser and never reach the server, so
 * there is no status code for them and this command does not apply.
 *
 * @param {string|object} routeMatcher - anything `cy.intercept` accepts, matching the download request
 */
Cypress.Commands.add('watchDownloadRequest', (routeMatcher) => {
  'use strict';

  downloadRequestIsWatched = true;
  cy.intercept(routeMatcher).as(DOWNLOAD_REQUEST_ALIAS);
});

/**
 * checks download files
 *
 * check that
 * - the request delivering the file answered with 200, if it was announced with `cy.watchDownloadRequest()`
 * - a file exists with given name, the current date and the given ending
 * - the file has all the given headers in given order
 * - the files contains all the given lines, the order within the line needs to match (but not the order of all lines)
 *   and file may contain more lines
 *
 * HEADER1,HEADER2,HEADER3
 * v1a,v1b,v1c
 * v2a,v2b,v2c
 * v3a,v3b,v3c
 *
 * [[v3a,v3b,v3c],[v2a,v2b,v2c]]
 *
 * The browser writes the file while cypress already runs the next command, so the content is
 * checked inside a `should()` callback. That makes `cy.readFile` re-read the file until it matches,
 * which is the only thing that ties the check to the download it belongs to. A `then()` would look at
 * whatever happens to be on disk at that moment, which is the file of the previous download when
 * the same page is downloaded twice.
 *
 * The verified file is removed afterwards. Downloads are named after the page and the current date,
 * so every download of a page uses the same name, and a leftover file would make the browser write
 * the next one as 'name (1).csv' while the check keeps reading the stale 'name.csv'.
 */

Cypress.Commands.add(
  'checkDownloadByContent',
  (filename, fileEnding, headerList, contentListList, quote = '"', wildcardFilename = false) => {
  const downloadsFolder = Cypress.config('downloadsFolder');
  // the date in the file name is the UTC date: the CSV buttons build it in UTC and the server runs in UTC
  const today = new Date();
  const year = today.getUTCFullYear();
  const month = String(today.getUTCMonth() + 1).padStart(2, '0');
  const day = String(today.getUTCDate()).padStart(2, '0');
  const date = `${year}-${month}-${day}`;

  const headerLineExpected = `${quote}${headerList.join(`${quote},${quote}`)}${quote}`;
  const expectedContentLines = contentListList.map(
    (contentList) => `${quote}${contentList.join(`${quote},${quote}`)}${quote}`
  );

  if (downloadRequestIsWatched) {
    downloadRequestIsWatched = false;
    cy.wait(`@${DOWNLOAD_REQUEST_ALIAS}`).its('response.statusCode')
      .should('equal', 200);
  }

  const checkContentAndCleanUp = (filepath) => {
    cy.readFile(filepath, 'utf8', { timeout: Cypress.config('defaultCommandTimeout') })
      .should((content) => {
        // `cy.readFile` yields null as long as the file is missing, so this reports a download that
        // never arrived, or one that the browser wrote under a different name
        expect(content, `content of the downloaded file ${filepath}`).to.be.a('string');
        const lines = content.split('\n');
        expect(lines[0], `header of ${filepath}`).to.equal(headerLineExpected);
        expectedContentLines.forEach((expectedContentLine) => {
          expect(lines, `lines of ${filepath}`).to.include(expectedContentLine);
        });
      });

    cy.exec(`rm -f "${filepath}"`, { log: false });
  };

  if (wildcardFilename) {
    // `cy.exec` is not retried by cypress, so the search has to be repeated until the file shows up
    const pattern = `${filename}_${date}*${fileEnding}`;
    const findDownloadedFile = (remainingTries) => 
      cy.exec(`find "${downloadsFolder}" -name "${pattern}" -type f`, { failOnNonZeroExit: false, log: false })
      .then(({ stdout }) => {
        const found = stdout.trim().split('\n').filter((line) => line !== '');
        if (found.length > 0) {
          return checkContentAndCleanUp(found[0]);
        }
        if (remainingTries <= 0) {
          throw new Error(`no file matching '${pattern}' was downloaded to ${downloadsFolder}`);
        }
        // eslint-disable-next-line cypress/no-unnecessary-waiting -- pause between the retries of `cy.exec`
        cy.wait(500, { log: false });
        return findDownloadedFile(remainingTries - 1);
      });

    findDownloadedFile(Math.ceil(Cypress.config('defaultCommandTimeout') / 500));
  } else {
    checkContentAndCleanUp(path.join(downloadsFolder, `${filename}_${date}${fileEnding}`));
  }
  }
);


Cypress.Commands.add('checkDownloadByContentOfFixture', (fixtureFileName, quote = '"', wildcardFilename = false) => {
  cy.fixture(`downloadChecks/${fixtureFileName}`).then((config) => {
    cy.checkDownloadByContent(config.filename, config.extension, config.header, config.data, quote, wildcardFilename);
  });
});

/**
 * Fails when the page does not show the given project.
 *
 * The options of the project selection link to the page of their project, so their value carries
 * the project name as it appears in the URL. The visible text cannot be used for this, that one is
 * the display name of the project.
 */
const assertSelectedProject = (projectName) => {
  cy.get('select#project option:selected', { log: false }).should(($option) => {
    // the base is only needed to parse the relative link, it does not reach any server
    const shown = new URL($option.attr('value'), 'http://localhost').searchParams.get('project');
    expect(shown, 'project shown by the page').to.equal(projectName);
  });
};

/**
 * Visits a page for a given project and makes sure the page really shows that project.
 *
 * When the project of the URL is not available to the logged in user, OTP puts them on the first
 * project they may see, without any visible error. A test then runs against different data than it
 * asked for, and depending on the test that stays unnoticed or shows up much later as a download
 * whose file name does not match. Both cases mean the test is wrong, so the mismatch is reported
 * here, right where it happens.
 *
 * Use this instead of `cy.visit()` wherever a page is opened for a specific project. It does not
 * apply to pages without the project selection, for example the project filter of workflowConfig,
 * which is a different concept.
 *
 * @param {string} url - the page to visit, without the project parameter; further parameters and a
 *                       fragment are kept
 * @param {string} projectName - name of the project, added as the parameter 'project'
 * @param {object} options - passed on to `cy.visit()`
 */
Cypress.Commands.add('visitProjectPage', (url, projectName, options = {}) => {
  const target = new URL(url, 'http://localhost');
  target.searchParams.set('project', projectName);

  cy.visit(`${target.pathname}${target.search}${target.hash}`, options);
  assertSelectedProject(projectName);
});

Cypress.Commands.add('clearDownloadsFolder', () => {
  'use strict';

  const downloadsFolder = Cypress.config('downloadsFolder');

  cy.exec(`mkdir -p "${downloadsFolder}" && rm -rf "${downloadsFolder}"/*`, {
    log: true,
    failOnNonZeroExit: false
  });
});

Cypress.Commands.add('checkAccessDenied', (url) => {
  cy.checkAccessDenied(url, 403);
});

Cypress.Commands.add('checkAccessDenied', (url, statusCode) => {
  'use strict';

  cy.request({
    url,
    followRedirect: false,
    failOnStatusCode: false
  }).then((resp) => {
    expect(resp.status).to.be.eq(statusCode || 403);
  });
});

Cypress.Commands.add('checkNotFound', (url) => {
  'use strict';

  cy.request({
    url,
    followRedirect: false,
    failOnStatusCode: false
  }).then((resp) => {
    expect(resp.status).to.be.eq(404);
  });
});

/**
 * Waits until a Bootstrap modal has finished its fade-in transition, not just until it is visible.
 *
 * While the transition is running, Bootstrap ignores `hide()` (and therefore any `data-bs-dismiss` button), so a
 * confirm/close click right after `be.visible` can leave the modal open and covering the page. At the end of the
 * transition Bootstrap focuses the modal and only then clears its transitioning state, so the focus marks the point
 * from which the modal can be dismissed (and from which typing into its inputs no longer loses focus).
 */
Cypress.Commands.add('waitForModalShown', (modalSelector) => {
  'use strict';

  cy.get(modalSelector).should('be.visible').and('have.focus');
});

/**
 * Command to check the input for correctness, to prevent flaky inputs
 */
Cypress.Commands.add('checkedTyping', (commandFn, input) => {
  'use strict';

  commandFn().clear().type(input).invoke('val')
    .then((currentValue) => {
      if (currentValue.toString() !== input.toString()) {
        cy.checkedTyping(commandFn, input);
      }
    });
});

/** Command to set a processing option for preparation of a test */
Cypress.Commands.add('setProcessingOption', (optionName, value) => {
  'use strict';

  cy.visit('/processingOption/index');
  cy.get('table tr').contains(optionName).parent().as('optionRow');

  cy.get('@optionRow').find('.form-control').then((element) => {
    if (element.val() !== value) {
      cy.intercept('/processingOption/update*').as('updateProcessingOption');
      cy.get('@optionRow').find('[title="Edit"]').click();

      if (element.get(0).tagName === 'SELECT') {
        cy.wrap(element).select(value, { force: true });
      } else {
        // replace the current value, `type` alone would append to it and fail for an empty value
        cy.wrap(element).clear({ force: true });
        if (value !== '') {
          cy.wrap(element).type(value, { force: true });
        }
      }

      cy.get('@optionRow').contains('Save').click({ force: true });
      cy.wait('@updateProcessingOption').its('response.statusCode').should('eq', 200);
    }
  });
});

/**
 * Intercept the number #index (1 based index) HTTP call with the same method and URL
 * E.g.: 3 HTTP requests are sent, but you want to intercept the 2nd one, then specify: index = 2
 * @param method can be GET, POST, PUT, DELETE, PATCH, default is GET
 * @param index is 1 based index
 */
Cypress.Commands.add('interceptAt', (alias, url, index, method) => {
  'use strict';

  let intercepted = 0;
  cy.intercept(method || 'GET', url, (req) => {
    intercepted += 1;
    if (intercepted === index) {
      req.alias = alias;
    }
  });
});

const validateSession = () => {
  'use strict';

  return new Promise((resolve, reject) => {
    cy.getCookie('CY_LOGIN_TIME').then((cookie) => {
      const loginTimeDiff = new Date() - new Date(cookie.value);
      if (loginTimeDiff > 900000) {
        reject();
      } else {
        cy.getCookie('JSESSIONID').then((jSessionCookie) => {
          if (jSessionCookie) {
            resolve();
          } else {
            reject();
          }
        });
      }
    });
  });
};

/**
 * Command to log to cypress and to the console.
 *
 * It is helpful for dubbing in the ci, since there the cypress logs are only partly available in the screenshot,
 * but not all before.
 */
Cypress.Commands.add('logBoth', (text) => {
  'use strict';

  cy.log(text);
  cy.task('log', text);
});

/**
 * Command for logging when a switch is turned on to avoid logging too much in the CI pipeline.
 *
 * The environment variable CYPRESS_LOG_DEBUG_ENABLED must be set to true to enable it.
 * This could be useful for performing local cypress test.
 */
Cypress.Commands.add('logDebug', (message, ...args) => {
  if (Cypress.expose('LOG_DEBUG_ENABLED')) {
    return cy.log(`debug: ${message}`, args);
  }
  return undefined;
});

/**
 * Command to toggle a button and check the expected result
 * @param {string} buttonText - The text content of the button to find
 * @param {string} expectedSelector - The selector to verify after clicking
 * @param {(currentSubject: JQuery<HTMLElement>) => void} assertionCallback - Callback for assertions
 * @example
 * ```
 * cy.toggleButton('Show Edit', '.edit-switches', ($el) => {
 *   expect($el).to.be.visible;
 * });
 * ```
 */
Cypress.Commands.add('toggleButton', (buttonText, expectedSelector, assertionCallback) => {
  'use strict';

  cy.contains('button', buttonText).should('exist').click();
  return cy.get(expectedSelector)
    .should('exist').should(assertionCallback);
});

/**
 * Command to select an available option (by default the first) from a dropdown
 * @param {string} selectName - The name attribute of the select element
 * @param {number} optionIndex - The index of the option to select (default: 1 to skip the placeholder)
 * @example
 * ```
 * cy.selectAvailableOptionFromDropdown('property');
 * cy.selectAvailableOptionFromDropdown('seqType.id', 2);
 * ```
 */

Cypress.Commands.add('selectAvailableOptionFromDropdown', (selectName, optionIndex = 1) => {
  // the options can be filled after the page is loaded, so wait for the requested one instead of reading them once
  cy.get(`select[name="${selectName}"] option`).eq(optionIndex).should('exist').invoke('val')
    .then((option) => {
      cy.get(`select[name="${selectName}"]`).select(option, { force: true });
    });
});
