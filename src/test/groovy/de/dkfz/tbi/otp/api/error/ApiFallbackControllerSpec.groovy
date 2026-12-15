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
package de.dkfz.tbi.otp.api.error

import groovy.json.JsonSlurper
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.test.web.servlet.MockMvc
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.otp.api.ApiMockMvcFactory
import de.dkfz.tbi.otp.api.dataimport.DataImportApiController
import de.dkfz.tbi.otp.dataimport.DataImportRequestService

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request

class ApiFallbackControllerSpec extends Specification {

    DataImportRequestService dataImportRequestService = Mock(DataImportRequestService)
    MockMvc mockMvc = ApiMockMvcFactory.build([(DataImportRequestService): dataImportRequestService], [DataImportApiController])

    @Unroll
    void "#method #path, when no handler exists for the path and method, answers 404 as JSON"() {
        when:
        MockHttpServletResponse response = perform(method, path)

        then:
        0 * dataImportRequestService._
        response.status == 404
        response.contentType == MediaType.APPLICATION_PROBLEM_JSON_VALUE
        json(response) == [type: "about:blank", title: "Not Found", status: 404, detail: "No REST API endpoint for ${method} ${path}", instance: path]

        where:
        method            | path
        HttpMethod.GET    | "/api/v1/unknown"
        HttpMethod.POST   | "/api/v1/auth/token"
        HttpMethod.GET    | "/api"
        HttpMethod.DELETE | "/api/v1/data-import/requests/1/children/2"
        HttpMethod.PUT    | "/api/v1/data-import/requests/1"
        HttpMethod.PATCH  | "/api/v1/data-import/requests/1"
        HttpMethod.DELETE | "/api/v1/data-import/requests"
    }

    void "OPTIONS is not handled by the fallback but answered by Spring MVC itself with the allowed methods"() {
        when:
        MockHttpServletResponse response = perform(HttpMethod.OPTIONS, "/api/v1/data-import/requests")

        then:
        0 * dataImportRequestService._
        response.status == 200
        // Spring MVC does not sort the methods
        response.getHeader("Allow").split(",") as Set == ["POST", "OPTIONS"] as Set
    }

    private MockHttpServletResponse perform(HttpMethod method, String path) {
        return mockMvc.perform(request(method, path)).andReturn().response
    }

    private static Object json(MockHttpServletResponse response) {
        return new JsonSlurper().parseText(response.contentAsString)
    }
}
