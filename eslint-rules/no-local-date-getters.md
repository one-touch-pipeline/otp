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

# Disallow local-time Date getters and setters in Cypress code

`local/no-local-date-getters` reports calls of the local-time `Date` getters and
setters in Cypress E2E and support files. It runs through `npm run lint`.

The server and the CSV download buttons build dates in UTC. A test that builds
the expected value in the local time of the machine running Cypress gets a
different date shortly after midnight (before 01:00/02:00 CET/CEST) and fails.
This was one of the causes of the flaky tests fixed in otp-3083.

| Reported method | Use instead      |
|-----------------|------------------|
| `getFullYear`   | `getUTCFullYear` |
| `getMonth`      | `getUTCMonth`    |
| `getDate`       | `getUTCDate`     |
| `getDay`        | `getUTCDay`      |
| `getHours`      | `getUTCHours`    |
| `getMinutes`    | `getUTCMinutes`  |
| `getSeconds`    | `getUTCSeconds`  |
| `setFullYear`   | `setUTCFullYear` |
| `setMonth`      | `setUTCMonth`    |
| `setDate`       | `setUTCDate`     |
| `setHours`      | `setUTCHours`    |
| `setMinutes`    | `setUTCMinutes`  |
| `setSeconds`    | `setUTCSeconds`  |

```javascript
// reported
const day = new Date().getDate();

// accepted
const day = new Date().getUTCDate();
```

The rule recognizes `date.getDate()`, `date['getDate']()` and optional chaining.
It does not know the type of the object, so a method with the same name on any
object is reported as well. Cypress code currently uses no date library with such
methods.

Not reported:

- `getMilliseconds`, which does not depend on the time zone, and
  `setMilliseconds`, which changes the value only in the repeated hour at the
  end of daylight saving time. The rule does not report it to stay simple,
  but it is not fully time-zone-safe.
- the deprecated `getYear`/`setYear`, `toLocale*String`, `getTimezoneOffset`
- `new Date(year, month, day)` and dynamic method names (`date[method]()`)

The rule offers an editor suggestion that replaces the method name with its UTC
variant. There is no automatic fix, because switching to UTC changes the value
and has to be checked by the author.

When local time is really intended, disable the rule for that line and give the
reason after `--`:

```javascript
// eslint-disable-next-line local/no-local-date-getters -- The page shows the local time of the browser
cy.get('#clock').should('contain', new Date().getHours());
```
