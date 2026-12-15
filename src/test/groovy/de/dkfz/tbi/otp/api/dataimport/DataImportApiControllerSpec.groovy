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
package de.dkfz.tbi.otp.api.dataimport

import groovy.json.JsonSlurper
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.RequestBuilder
import spock.lang.Specification

import de.dkfz.tbi.otp.api.ApiMockMvcFactory
import de.dkfz.tbi.otp.dataimport.DataImportRequestResult
import de.dkfz.tbi.otp.dataimport.DataImportRequestService

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post

class DataImportApiControllerSpec extends Specification {

    private static final String PATH = "/api/v1/data-import/requests"
    private static final String BODY = '{"dataType": "ONT", "message": "Grüße"}'

    DataImportRequestService dataImportRequestService = Mock(DataImportRequestService)
    MockMvc mockMvc = ApiMockMvcFactory.build([(DataImportRequestService): dataImportRequestService], [DataImportApiController])

    void "create, when the request is accepted, answers 201 with the reference of the request and passes the body as UTF-8 text"() {
        when:
        MockHttpServletResponse response = perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY.getBytes("UTF-8")))

        then:
        1 * dataImportRequestService.submitImportRequest(BODY) >> DataImportRequestResult.accept(
                new DataImportRequestResult.Accepted("202612010001", 5L, "ONT", 2, ["project_1", "project_2"]),
        )
        response.status == 201
        response.contentType == MediaType.APPLICATION_JSON_VALUE
        response.getHeader("Location") == null
        json(response) == [ticketNumber: "202612010001", registerDataSetId: 5, dataType: "ONT", version: 2, projects: ["project_1", "project_2"]]
    }

    void "create, when the request is rejected, answers 400 listing all errors"() {
        when:
        MockHttpServletResponse response = perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))

        then:
        1 * dataImportRequestService.submitImportRequest(BODY) >> DataImportRequestResult.reject([
                new DataImportRequestResult.ErrorDetail("unknown.project", "#/rows/0/project", "Unknown project"),
                new DataImportRequestResult.ErrorDetail("path.not.found", "#/rows/1/file", "The path does not exist"),
        ])
        response.status == 400
        response.contentType == MediaType.APPLICATION_PROBLEM_JSON_VALUE
        Map body = json(response) as Map
        body.status == 400
        body.detail == "Validation failed"
        body.instance == PATH
        body.errors == [
                [field: "#/rows/0/project", code: "unknown.project", message: "Unknown project"],
                [field: "#/rows/1/file", code: "path.not.found", message: "The path does not exist"],
        ]
    }

    void "create, when the content type is not JSON, answers 415 and does not call the service"() {
        when:
        MockHttpServletResponse response = perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content(BODY))

        then:
        0 * dataImportRequestService._
        response.status == 415
        response.contentType == MediaType.APPLICATION_PROBLEM_JSON_VALUE
    }

    void "create, when there is no content type, answers 415 and does not call the service"() {
        when:
        MockHttpServletResponse response = perform(post(PATH).content(BODY))

        then:
        0 * dataImportRequestService._
        response.status == 415
    }

    void "create, when there is no body, answers 400 and does not call the service"() {
        when:
        MockHttpServletResponse response = perform(post(PATH).contentType(MediaType.APPLICATION_JSON))

        then:
        0 * dataImportRequestService._
        response.status == 400
        response.contentType == MediaType.APPLICATION_PROBLEM_JSON_VALUE
    }

    void "create, when the service throws an unexpected exception, answers 500 without details"() {
        when:
        MockHttpServletResponse response = perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))

        then:
        1 * dataImportRequestService.submitImportRequest(BODY) >> { throw new IllegalStateException("secret internal detail") }
        response.status == 500
        !response.contentAsString.contains("secret internal detail")
    }

    void "other HTTP methods on the path are answered like unknown endpoints with 404 by the fallback of the API"() {
        when:
        MockHttpServletResponse response = perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(PATH))

        then:
        0 * dataImportRequestService._
        response.status == 404
    }

    private MockHttpServletResponse perform(RequestBuilder request) {
        return mockMvc.perform(request).andReturn().response
    }

    private static Object json(MockHttpServletResponse response) {
        return new JsonSlurper().parseText(response.contentAsString)
    }
}
