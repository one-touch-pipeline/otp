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

import org.springframework.beans.factory.config.BeanDefinitionCustomizer
import org.springframework.context.annotation.AnnotationConfigUtils
import org.springframework.context.annotation.Configuration
import org.springframework.mock.web.MockServletContext
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.support.GenericWebApplicationContext
import org.springframework.web.servlet.config.annotation.EnableWebMvc

import de.dkfz.tbi.otp.api.error.ApiExceptionHandler
import de.dkfz.tbi.otp.api.error.ApiFallbackController

import java.util.function.Supplier

/**
 * Builds a {@link MockMvc} on a minimal Spring MVC context holding only the REST API controllers and their exception handler,
 * so the real request mapping, message conversion, and validation can be used without starting OTP.
 * Method security ({@code @PreAuthorize}) and the API filter chain are not part of it; see ApiSecurityIntegrationSpec.
 */
class ApiMockMvcFactory {

    /**
     * @param services the (mocked) services the controllers need, by their class
     * @param controllers the controllers to register
     */
    static MockMvc build(Map<Class<?>, Object> services, List<Class<?>> controllers) {
        GenericWebApplicationContext context = new GenericWebApplicationContext(new MockServletContext())
        AnnotationConfigUtils.registerAnnotationConfigProcessors(context)
        services.each { Class<?> serviceClass, Object service ->
            context.registerBean(serviceClass as Class<Object>, { -> service } as Supplier<Object>)
        }
        ([WebMvcConfiguration, ApiFallbackController, ApiExceptionHandler] + controllers).each { Class<?> beanClass ->
            context.registerBean(beanClass, [] as BeanDefinitionCustomizer[])
        }
        context.refresh()
        return MockMvcBuilders.webAppContextSetup(context).build()
    }

    @Configuration
    @EnableWebMvc
    static class WebMvcConfiguration {
    }
}
