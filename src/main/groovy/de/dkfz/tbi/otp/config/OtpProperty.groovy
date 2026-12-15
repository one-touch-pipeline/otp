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
package de.dkfz.tbi.otp.config

import grails.util.Environment

enum OtpProperty {
    OIDC_ENABLED('otp.security.oidc.enabled', TypeValidators.BOOLEAN, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), 'false'),
    OIDC_CLIENT('otp.security.oidc.client', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.DEVELOPMENT)),
    OIDC_REDIRECT_URI('otp.security.oidc.redirectUri', TypeValidators.URI_STRING, EnumSet.of(UsedIn.DEVELOPMENT)),

    LDAP_ENABLED('otp.security.ldap.enabled', TypeValidators.BOOLEAN, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), 'true'),
    LDAP_SERVER('otp.security.ldap.server', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    LDAP_MANAGER_DN('otp.security.ldap.managerDn', TypeValidators.SINGLE_LINE_TEXT_OPTIONAL, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    LDAP_MANAGER_PASSWORD('otp.security.ldap.managerPw', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    LDAP_SEARCH_BASE('otp.security.ldap.search.base', TypeValidators.SINGLE_LINE_TEXT_OPTIONAL, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    LDAP_SEARCH_ATTRIBUTE('otp.security.ldap.search.attribute', TypeValidators.SINGLE_LINE_TEXT_OPTIONAL, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    TRUSTSTORE_PATH("otp.trustStore.path", TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), '/tmp'),
    TRUSTSTORE_PASSWORD("otp.trustStore.password", TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), 'invalid'),
    TRUSTSTORE_TYPE("otp.trustStore.type", TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), 'jks'),

    KEYCLOAK_SERVER('otp.security.keycloak.server', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.DEVELOPMENT)),
    KEYCLOAK_REALM('otp.security.keycloak.realm', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.DEVELOPMENT)),
    KEYCLOAK_CLIENT_ID('otp.security.keycloak.clientId', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.DEVELOPMENT)),
    KEYCLOAK_CLIENT_SECRET('otp.security.keycloak.clientSecret', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.DEVELOPMENT)),

    GRAILS_CONSOLE('otp.security.console.enabled', TypeValidators.BOOLEAN, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), 'false'),
    /**
     * The relative path to the grails console without the domain path, for example: /otp/console
     */
    GRAILS_CONSOLE_RELATIVE_PATH('otp.security.console.relativePath', TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.PRODUCTION)),

    SCHEDULER('otp.scheduler', TypeValidators.JOB_SCHEDULER, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST)),

    SSH_HOST('otp.ssh.host', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST)),
    SSH_PORT('otp.ssh.port', TypeValidators.POSITIVE_NUMBER, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST), '22'),
    SSH_TIMEOUT('otp.ssh.timeout', TypeValidators.POSITIVE_NUMBER, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST), '0'),
    SSH_AUTH_METHOD('otp.ssh.authMethod', TypeValidators.SSH_AUTH_METHOD, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST),
            SshAuthMethod.SSH_AGENT.configName),
    SSH_USER('otp.ssh.user', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST)),
    /**
     * Used for {@link SshAuthMethod#KEY_FILE}
     */
    SSH_KEY_FILE('otp.ssh.keyFile', TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST),
            System.getProperty("user.home") + "/.ssh/id_rsa"),
    /**
     * Used for {@link SshAuthMethod#PASSWORD}
     */
    SSH_PASSWORD('otp.ssh.password', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST), "invalid"),

    PATH_STACK_TRACES('otp.errorLogging.stacktraces', TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT),
            "${System.getProperty("user.dir")}/logs/stacktraces"),
    PATH_JOB_LOGS('otp.logging.jobLogDir', TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT),
            "${System.getProperty("user.dir")}/logs/jobs"),
    PATH_PROCESSING_ROOT('otp.processing.root.path', TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.PRODUCTION)),
    PATH_PROJECT_ROOT('otp.root.path', TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    PATH_CLUSTER_LOGS_OTP('otp.logging.root.path', TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    PATH_TOOLS('otp.path.tools', TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.PRODUCTION, UsedIn.WORKFLOW_TEST)),
    PATH_METADATA_STORAGE('otp.path.metadata.storage', TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    PATH_SCRIPTS_OUTPUT('otp.path.script.root', TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.PRODUCTION)),

    DATABASE_SERVER('otp.database.server', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    DATABASE_PORT('otp.database.port', TypeValidators.POSITIVE_NUMBER, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    DATABASE_SCHEMA('otp.database.database', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    DATABASE_USERNAME('otp.database.username', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    DATABASE_PASSWORD('otp.database.password', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT)),
    /**
     * The count of maximum active connections to the database. Default to 100.
     */
    DATABASE_MAX_ACTIVE_CONNECTION('otp.database.max.active.connection', TypeValidators.POSITIVE_NUMBER, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT),
            "100"),
    /**
     * The time in seconds to wait for a connection from the database pool.
     * If the connection is not available within this time, an exception is thrown.
     * Default to 10 seconds.
     */
    DATABASE_MAX_WAIT_FOR_CONNECTION('otp.database.max.wait.for.connection', TypeValidators.POSITIVE_NUMBER, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT),
            "10"),

    /**
     * The time in minutes after which a connection will be closed.
     * Default to 60 minutes.
     */
    DATABASE_MAX_AGE_IN_MINUTES('otp.database.max.age.in.minutes', TypeValidators.POSITIVE_NUMBER, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), "60"),

    /**
     * The maximum size of a single result set read by the JDBC driver (pgjdbc 'maxResultBuffer'), for example '2G' or
     * '10p' (percent of the maximum heap). Protects the JVM against queries loading huge result sets.
     * Ignored for H2. Default to 10 percent of the heap.
     */
    DATABASE_MAX_RESULT_BUFFER('otp.database.max.result.buffer', TypeValidators.MAX_RESULT_BUFFER, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), "10p"),

    /**
     * The maximum size of a single result set for queries of the groovy web console, see {@link #DATABASE_MAX_RESULT_BUFFER}.
     * Default to 5 percent of the heap.
     */
    DATABASE_CONSOLE_MAX_RESULT_BUFFER('otp.database.console.max.result.buffer', TypeValidators.MAX_RESULT_BUFFER,
            EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), "5p"),

    /**
     * The PostgreSQL 'statement_timeout' for queries of the groovy web console, for example '30s' or '5min'.
     * The limit applies to each single statement, not to the whole script. Ignored for H2. Default to 30 seconds.
     *
     * <p>A console script that needs a longer timeout for a single statement must raise it only for its own transaction:
     * <pre>
     * SeqType.withTransaction {
     *     SeqType.withSession { session ->
     *         session.createNativeQuery("SET LOCAL statement_timeout = '10min'").executeUpdate()
     *         // long running statement here
     *     }
     * }
     * </pre>
     * Never use a plain {@code SET statement_timeout}: the setting stays on the pooled connection until it is borrowed
     * again.</p>
     */
    DATABASE_CONSOLE_STATEMENT_TIMEOUT('otp.database.console.statement.timeout', TypeValidators.POSTGRES_DURATION,
            EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), "30s"),

    /**
     * Maximum PostgreSQL lock wait for both the application and console pools. Default is 5 minutes; ignored for H2.
     * Use {@code SET LOCAL lock_timeout} inside a transaction when a particular operation needs a different limit.
     */
    DATABASE_LOCK_TIMEOUT('otp.database.lock.timeout', TypeValidators.POSTGRES_DURATION,
            EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), "5min"),

    /**
     * Maximum time a PostgreSQL session may remain idle in a transaction, for both pools. Default is 60 minutes;
     * ignored for H2.
     */
    DATABASE_IDLE_IN_TRANSACTION_TIMEOUT('otp.database.idle.in.transaction.timeout', TypeValidators.POSTGRES_DURATION,
            EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), "60min"),

    /**
     * The count of maximum active connections to the database for the groovy web console. Default to 5.
     */
    DATABASE_CONSOLE_MAX_ACTIVE_CONNECTION('otp.database.console.max.active.connection', TypeValidators.POSITIVE_NUMBER,
            EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), "5"),

    CONFIG_EMAIL_ENABLED('otp.mail.allowOtpToSendMails', TypeValidators.BOOLEAN, EnumSet.of(UsedIn.PRODUCTION), 'false'),
    CONFIG_EMAIL_SERVER('otp.mail.server', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION), 'localhost'),
    CONFIG_EMAIL_PORT('otp.mail.port', TypeValidators.POSITIVE_NUMBER, EnumSet.of(UsedIn.PRODUCTION), '25'),
    CONFIG_EMAIL_USERNAME('otp.mail.username', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION), ''),
    CONFIG_EMAIL_PASSWORD('otp.mail.password', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION), ''),

    /**
     * The url of the wes server, for example: https://localhost:443/ga4gh/wes/v1
     */
    WES_URL('otp.wes.url', TypeValidators.URL_STRING, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST)),
    /**
     * The base data directory as configured in weskit
     */
    WES_BASE_DATA_DIRECTORY('otp.wes.data.directory', TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST)),
    /**
     * Base URL of the authentication Endpoint (Example: http://keycloak-server:8080/auth/realms/WESkit/protocol/openid-connect/token)
     */
    WES_AUTH_TOKEN_URI('otp.wes.auth.tokenUri', TypeValidators.URI_STRING, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST)),
    /**
     * oAuth2 client_id of the otp user on the oAuth2 server used for the wes authentication
     */
    WES_AUTH_CLIENT_ID('otp.wes.auth.clientId', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST)),
    /**
     * oAuth2 client_secret of the otp user on the oAuth2 server used for the wes authentication
     */
    WES_AUTH_CLIENT_SECRET('otp.wes.auth.clientSecret', TypeValidators.SINGLE_WORD_TEXT,
            EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT, UsedIn.WORKFLOW_TEST)),

    CONFIG_JOB_SYSTEM_START('otp.jobsystem.start', TypeValidators.BOOLEAN, EnumSet.of(UsedIn.PRODUCTION), 'false'),
    CONFIG_SERVER_URL('otp.server.url', TypeValidators.URL_STRING, EnumSet.of(UsedIn.PRODUCTION)),
    CONFIG_ENVIRONMENT_NAME('otp.environment.name', TypeValidators.SINGLE_LINE_TEXT_OPTIONAL, EnumSet.of(UsedIn.PRODUCTION), null),
    CONFIG_AUTO_IMPORT_SECRET('otp.autoimport.secret', TypeValidators.SINGLE_LINE_TEXT_OPTIONAL, EnumSet.of(UsedIn.PRODUCTION), ''),

    /**
     * Shared secret that clients of the REST API (all paths below {@code /api/}) send as {@code Authorization: Bearer <secret>}.
     * Must be at least 32 characters long, otherwise OTP does not start. While it is empty (the default), the REST API is disabled.
     */
    API_SECRET('otp.api.secret', TypeValidators.SINGLE_WORD_TEXT_OPTIONAL_MIN_32, EnumSet.of(UsedIn.PRODUCTION, UsedIn.DEVELOPMENT), ''),

    TEST_TESTING_GROUP('otp.testing.group', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.WORKFLOW_TEST, UsedIn.TEST)),
    TEST_TESTING_PROJECT_UNIX_GROUP('otp.testing.project.unix.group', TypeValidators.SINGLE_WORD_TEXT, EnumSet.of(UsedIn.WORKFLOW_TEST, UsedIn.TEST)),
    TEST_WORKFLOW_INIT_SCRIPT("otp.testing.workflows.init.script", TypeValidators.ABSOLUTE_PATH, EnumSet.of(UsedIn.WORKFLOW_TEST)),

    /**
     * Enable scheduler in development mode
     */
    SCHEDULER_ENABLED('otp.scheduler.enabled', TypeValidators.BOOLEAN, EnumSet.of(UsedIn.DEVELOPMENT), 'false'),

    /**
     * Enable the feature-flagged testing endpoints (see {@code TestingController}) used to isolate Cypress E2E tests
     * via a rolled-back database transaction. Must only ever be enabled in test/development environments; the
     * endpoints return HTTP 403 while this is not explicitly set to {@code true}.
     */
    TESTING_ENDPOINTS_ENABLED('otp.testing.endpoints.enabled', TypeValidators.BOOLEAN, EnumSet.of(UsedIn.DEVELOPMENT), 'false'),

    /**
     * Properties holding credentials: their values must never be shown, e.g. in validation errors or logs.
     */
    static final Set<OtpProperty> SECRETS = EnumSet.of(
            LDAP_MANAGER_PASSWORD,
            TRUSTSTORE_PASSWORD,
            KEYCLOAK_CLIENT_SECRET,
            SSH_PASSWORD,
            DATABASE_PASSWORD,
            CONFIG_EMAIL_PASSWORD,
            WES_AUTH_CLIENT_SECRET,
            CONFIG_AUTO_IMPORT_SECRET,
            API_SECRET,
    )

    final String key

    final TypeValidators validator

    /**
     * In which environments is this property <em>required</em>?
     *
     * @see PropertiesValidationService
     */
    EnumSet<UsedIn> usedIn

    final String defaultValue

    OtpProperty(String key, TypeValidators validator, EnumSet<UsedIn> usedIn, String defaultValue = null) {
        assert key
        assert validator
        assert usedIn

        this.key = key
        this.validator = validator
        this.usedIn = usedIn
        this.defaultValue = defaultValue
    }

    boolean isSecret() {
        return this in SECRETS
    }

    static OtpProperty getByKey(String key) {
        return values().find {
            it.key == key
        }
    }
}

/**
 * Potential Environments for OTP execution.
 *
 * Closely aligned, but not identical with, {@link Environment}, as we treat "workflow tests" as a pseudo-environment.
 */
enum UsedIn {
    DEVELOPMENT,
    PRODUCTION,
    TEST,
    WORKFLOW_TEST,
}
