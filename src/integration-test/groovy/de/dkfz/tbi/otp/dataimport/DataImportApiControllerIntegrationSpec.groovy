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
package de.dkfz.tbi.otp.dataimport

import grails.gorm.transactions.Rollback
import grails.testing.mixin.integration.Integration
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.grails.web.servlet.mvc.GrailsWebRequestFilter
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.mock.web.MockServletConfig
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextImpl
import org.springframework.security.web.FilterChainProxy
import org.springframework.security.web.context.HttpSessionSecurityContextRepository
import org.springframework.web.context.WebApplicationContext
import org.springframework.web.servlet.DispatcherServlet
import spock.lang.Specification
import spock.lang.TempDir

import de.dkfz.tbi.otp.TestConfigService
import de.dkfz.tbi.otp.administration.Mail
import de.dkfz.tbi.otp.config.OtpProperty
import de.dkfz.tbi.otp.dataprocessing.ProcessingOption
import de.dkfz.tbi.otp.domainFactory.dataimport.DataImportDomainFactory
import de.dkfz.tbi.otp.infrastructure.FileService
import de.dkfz.tbi.otp.job.processing.RemoteShellHelper
import de.dkfz.tbi.otp.ngsdata.DomainFactory
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.security.Role
import de.dkfz.tbi.otp.security.User
import de.dkfz.tbi.otp.utils.LocalShellHelper
import de.dkfz.tbi.otp.workflow.WorkflowCreateState

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

@Rollback
@Integration
class DataImportApiControllerIntegrationSpec extends Specification implements DataImportDomainFactory {

    private static final String ENDPOINT = '/api/v1/data-import/requests'
    private static final String API_SECRET = 'test-data-import-api-secret-0123456789'

    @Autowired
    WebApplicationContext webApplicationContext

    @Autowired
    DispatcherServlet dispatcherServlet

    @Autowired
    FilterChainProxy springSecurityFilterChain

    @Autowired
    TestConfigService configService

    @Autowired
    FileService fileService

    @TempDir
    Path tempDir

    private GrailsWebRequestFilter grailsWebRequestFilter
    private RemoteShellHelper originalRemoteShellHelper

    void setup() {
        if (dispatcherServlet.servletConfig == null) {
            dispatcherServlet.init(new MockServletConfig(webApplicationContext.servletContext))
        }
        grailsWebRequestFilter = new GrailsWebRequestFilter()
        grailsWebRequestFilter.servletContext = webApplicationContext.servletContext

        configService.addOtpProperty(OtpProperty.API_SECRET, API_SECRET)

        originalRemoteShellHelper = fileService.remoteShellHelper
        fileService.remoteShellHelper = Mock(RemoteShellHelper) {
            executeCommandReturnProcessOutput(_) >> { String cmd -> LocalShellHelper.executeAndWait(cmd) }
        }
    }

    private void setupOptions() {
        DomainFactory.createProcessingOptionLazy(name: ProcessingOption.OptionName.TICKET_SYSTEM_NUMBER_PREFIX, value: 'OTRS')
        DomainFactory.createProcessingOptionLazy(name: ProcessingOption.OptionName.EMAIL_TICKET_SYSTEM, value: 'ticket@example.com')
    }

    void cleanup() {
        configService.clean()
        fileService.remoteShellHelper = originalRemoteShellHelper
    }

    private MockHttpServletResponse performPost(String payload, String authorizationHeader = null) {
        MockHttpServletRequest request = new MockHttpServletRequest(webApplicationContext.servletContext, 'POST', ENDPOINT)
        request.servletPath = ENDPOINT
        request.contentType = MediaType.APPLICATION_JSON_VALUE
        request.characterEncoding = StandardCharsets.UTF_8.name()
        request.content = payload.getBytes(StandardCharsets.UTF_8)
        if (authorizationHeader != null) {
            request.addHeader(HttpHeaders.AUTHORIZATION, authorizationHeader)
        }
        MockHttpServletResponse response = new MockHttpServletResponse()
        MockFilterChain chain = new MockFilterChain(dispatcherServlet, springSecurityFilterChain, grailsWebRequestFilter)
        chain.doFilter(request, response)
        return response
    }

    void "POST with valid Bearer secret and valid payload returns 201 Created and queues RegisterDataSet"() {
        given:
        setupOptions()
        Project project = createProject()
        DataTypeVersion version = createDataTypeVersion()
        Path file = Files.writeString(tempDir.resolve('ont.fastq.gz'), 'reads')

        String payload = JsonOutput.toJson([
                dataType    : version.dataType.name,
                version     : version.dataTypeVersion,
                ticketNumber: 202612010123,
                rows        : [
                        [project: project.name, file: file.toAbsolutePath().toString()],
                ],
        ])

        int mailCountBefore = Mail.count()

        when:
        MockHttpServletResponse response = performPost(payload, "Bearer ${API_SECRET}")

        then:
        response.status == 201
        Map responseBody = new JsonSlurper().parseText(response.contentAsString) as Map
        responseBody.ticketNumber == '202612010123'
        responseBody.dataType == version.dataType.name
        responseBody.version == version.dataTypeVersion
        responseBody.projects == [project.name]
        responseBody.registerDataSetId != null

        RegisterDataSet saved = RegisterDataSet.get(responseBody.registerDataSetId as Long)
        saved != null
        saved.state == WorkflowCreateState.WAITING
        saved.rawJsonData == payload
        Mail.count() == mailCountBefore + 1
    }

    void "POST with valid Bearer secret and invalid payload returns 400 Bad Request listing all errors"() {
        given:
        DataTypeVersion version = createDataTypeVersion()
        Path missingFile = tempDir.resolve('missing.fastq.gz')

        String payload = JsonOutput.toJson([
                dataType    : version.dataType.name,
                version     : version.dataTypeVersion,
                ticketNumber: 202612010456,
                rows        : [
                        [project: 'NoSuchProject', file: missingFile.toAbsolutePath().toString()],
                ],
        ])

        int registerCountBefore = RegisterDataSet.count()

        when:
        MockHttpServletResponse response = performPost(payload, "Bearer ${API_SECRET}")

        then:
        response.status == 400
        Map responseBody = new JsonSlurper().parseText(response.contentAsString) as Map
        responseBody.status == 400
        responseBody.detail == 'Validation failed'
        List<Map> errors = responseBody.errors as List<Map>
        errors.size() == 2
        errors.collect { [it.code, it.field] } as Set == [
                [DataImportRequestService.UNKNOWN_PROJECT, '#/rows/0/project'],
                [DataImportRequestService.PATH_NOT_FOUND, '#/rows/0/file'],
        ] as Set
        errors.every { it.message }
        RegisterDataSet.count() == registerCountBefore
    }

    void "POST with a content type other than JSON returns 415 Unsupported Media Type"() {
        given:
        MockHttpServletRequest request = new MockHttpServletRequest(webApplicationContext.servletContext, 'POST', ENDPOINT)
        request.servletPath = ENDPOINT
        request.contentType = MediaType.TEXT_PLAIN_VALUE
        request.content = '{}'.getBytes(StandardCharsets.UTF_8)
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer ${API_SECRET}")
        MockHttpServletResponse response = new MockHttpServletResponse()

        when:
        new MockFilterChain(dispatcherServlet, springSecurityFilterChain, grailsWebRequestFilter).doFilter(request, response)

        then:
        response.status == 415
    }

    void "POST with a body that is not JSON returns 400 Bad Request with the error of the request validation"() {
        when:
        MockHttpServletResponse response = performPost('{"dataType":', "Bearer ${API_SECRET}")

        then:
        response.status == 400
        Map responseBody = new JsonSlurper().parseText(response.contentAsString) as Map
        (responseBody.errors as List).size() == 1
    }

    void "GET /dataImportApiDoc/spec without OTP login redirects to login page"() {
        given:
        MockHttpServletRequest request = new MockHttpServletRequest(webApplicationContext.servletContext, 'GET', '/dataImportApiDoc/spec')
        request.servletPath = '/dataImportApiDoc/spec'
        MockHttpServletResponse response = new MockHttpServletResponse()

        when:
        new MockFilterChain(dispatcherServlet, springSecurityFilterChain, grailsWebRequestFilter).doFilter(request, response)

        then:
        response.status == 302
        response.redirectedUrl.contains('/auth/login')
    }

    void "GET /dataImportApiDoc/spec with authenticated OTP user returns OpenAPI YAML"() {
        given:
        User user = DomainFactory.createUser(acceptedPrivacyPolicy: true)
        MockHttpServletRequest request = new MockHttpServletRequest(webApplicationContext.servletContext, 'GET', '/dataImportApiDoc/spec')
        request.servletPath = '/dataImportApiDoc/spec'
        org.springframework.security.core.userdetails.User principal = new org.springframework.security.core.userdetails.User(
                user.username, '', [new SimpleGrantedAuthority(Role.ROLE_OPERATOR)]
        )
        request.session.setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(new UsernamePasswordAuthenticationToken(principal, null, principal.authorities)),
        )
        MockHttpServletResponse response = new MockHttpServletResponse()

        when:
        new MockFilterChain(dispatcherServlet, springSecurityFilterChain, grailsWebRequestFilter).doFilter(request, response)

        then:
        response.status == 200
        response.contentType.startsWith('application/yaml')
        response.contentAsString.contains('openapi: 3.0.3')
        response.contentAsString.contains('/api/v1/data-import/requests')
    }
}
