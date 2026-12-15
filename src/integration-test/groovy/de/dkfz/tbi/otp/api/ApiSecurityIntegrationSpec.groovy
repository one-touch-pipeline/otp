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
package de.dkfz.tbi.otp.api

import grails.gorm.transactions.Rollback
import grails.testing.mixin.integration.Integration
import groovy.json.JsonSlurper
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.otp.TestConfigService
import de.dkfz.tbi.otp.api.error.ApiErrorResponseHandler
import de.dkfz.tbi.otp.config.OtpProperty

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/**
 * Sends real HTTP requests to the running application to verify the wiring of the REST API: the API filter chain,
 * the shared-secret authentication, the Spring MVC controllers with JSON conversion and validation inside the Grails
 * application, and the separation from the session-based GUI.
 *
 * Every successful API request here also verifies that the GUI interceptors (privacy policy, project selection, ...)
 * are skipped for the API: they would fail for the API client, which is no OTP user.
 *
 * <p>The endpoint of the data import is used as the example of an API endpoint. Only requests are sent here that are rejected before
 * or by the validation of the import request, so nothing is written to the database. The processing of valid requests is tested in
 * DataImportApiControllerIntegrationSpec.</p>
 */
@Rollback
@Integration
class ApiSecurityIntegrationSpec extends Specification {

    static final String SECRET = "integration-test-api-secret-0123456789abcdef"

    static final String ENDPOINT = "/api/v1/data-import/requests"

    TestConfigService configService

    HttpClient httpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()

    void setup() {
        configService.addOtpProperty(OtpProperty.API_SECRET, SECRET)
    }

    void cleanup() {
        configService.clean()
    }

    void "API request without Authorization header is rejected with a JSON 401 instead of a login redirect"() {
        when:
        HttpResponse<String> response = send("GET", ENDPOINT)

        then:
        response.statusCode() == 401
        response.headers().firstValue("Content-Type").get().startsWith("application/problem+json")
        response.headers().firstValue("WWW-Authenticate").get() == 'Bearer realm="otp"'
        json(response) == [type: "about:blank", title: "Unauthorized", status: 401, detail: ApiErrorResponseHandler.MISSING_SECRET_MESSAGE,
                           instance: ENDPOINT]
    }

    @Unroll
    void "API request with #description is rejected with 401 '#message'"() {
        when:
        HttpResponse<String> response = send("GET", ENDPOINT, [Authorization: authorization])

        then:
        response.statusCode() == 401
        json(response).detail == message

        // variants of a wrong secret are covered by ApiAuthenticationServiceSpec; here only the wiring is checked
        where:
        description                 | authorization                                   || message
        "a wrong secret"            | "Bearer wrong-secret"                           || "Invalid API secret"
        "the secret via HTTP Basic" | "Basic ${"api:${SECRET}".bytes.encodeBase64()}" || ApiErrorResponseHandler.MISSING_SECRET_MESSAGE
    }

    void "API request with the secret as query parameter is rejected"() {
        expect:
        send("GET", "${ENDPOINT}?secret=${SECRET}").statusCode() == 401
    }

    void "API request with the correct secret is rejected while the API is disabled by a too short secret"() {
        given:
        String shortSecret = "short-secret"
        configService.addOtpProperty(OtpProperty.API_SECRET, shortSecret)

        when:
        HttpResponse<String> response = send("GET", ENDPOINT, [Authorization: "Bearer ${shortSecret}"])

        then:
        response.statusCode() == 401
        json(response).detail == "The OTP REST API is disabled"
    }

    void "API request with the secret is answered without creating an HTTP session"() {
        when:
        HttpResponse<String> response = send("POST", ENDPOINT, authorized(), "{}")

        then: "the request is authenticated and reaches the validation of the import request"
        response.statusCode() == 400
        !response.headers().allValues("Set-Cookie").any { it.startsWith("JSESSIONID") }
    }

    void "a request with another content type than JSON is rejected with a JSON 415"() {
        when:
        HttpResponse<String> response = send("POST", ENDPOINT, authorized() + ["Content-Type": "text/plain"], "name=x")

        then:
        response.statusCode() == 415
        response.headers().firstValue("Content-Type").get().startsWith("application/problem+json")
        json(response).status == 415
    }

    // these paths have no handler and test the fallback
    @Unroll
    void "#method #path with the secret is answered with a JSON 404"() {
        when:
        HttpResponse<String> response = send(method, path, authorized(), method == "POST" ? '{"name": "x"}' : null)

        then:
        response.statusCode() == 404
        response.headers().firstValue("Content-Type").get().startsWith("application/problem+json")
        json(response).status == 404

        where:
        method | path
        "GET"  | "/api/v1/unknown"
        "POST" | "/api/v1/auth/token"
        "GET"  | "/api"
        "PUT"  | "${ENDPOINT}/1"
    }

    void "the secret does not authenticate requests outside of the API which still use the GUI login"() {
        when:
        HttpResponse<String> response = send("GET", "/home/index", authorized())

        then:
        response.statusCode() == 302
        response.headers().firstValue("Location").get().contains("/auth/login")
    }

    private Map<String, String> authorized() {
        return [Authorization: "Bearer ${SECRET}".toString()]
    }

    private HttpResponse<String> send(String method, String path, Map<String, String> headers = [:], String body = null) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:${serverPort}${path}"))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
        if (body != null && !headers.containsKey("Content-Type")) {
            builder.header("Content-Type", "application/json")
        }
        headers.each { String key, String value -> builder.header(key, value.toString()) }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    }

    private static Object json(HttpResponse<String> response) {
        return new JsonSlurper().parseText(response.body())
    }
}
