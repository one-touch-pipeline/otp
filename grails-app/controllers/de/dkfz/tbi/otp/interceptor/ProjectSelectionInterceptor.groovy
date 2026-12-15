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
package de.dkfz.tbi.otp.interceptor

import groovy.transform.CompileStatic

import de.dkfz.tbi.otp.ProjectSelectionService
import de.dkfz.tbi.otp.api.ApiPaths
import de.dkfz.tbi.otp.project.ProjectService
import de.dkfz.tbi.otp.security.SecurityService

@CompileStatic
class ProjectSelectionInterceptor {
    ProjectService projectService
    ProjectSelectionService projectSelectionService
    SecurityService securityService

    int order = 2

    ProjectSelectionInterceptor() {
        matchAll()
                .except(controller: 'error')
                // feature-flagged Cypress test-isolation endpoints: must do no DB access, otherwise a per-request
                // savepoint here could be cascaded away by RELEASE SAVEPOINT and destroy a nested test savepoint
                .except(controller: 'testing')
                .except(uri: ApiPaths.ALL)
    }

    @Override
    boolean before() {
        if (securityService.loggedIn) {
            projectSelectionService.selectedProject = params.remove(ProjectSelectionService.PROJECT_SELECTION_PARAMETER) as String
        }
        return true
    }

    @Override
    boolean after() {
        if (model != null && securityService.loggedIn) {
            model.selectedProject = projectSelectionService.selectedProject
            model.availableProjects = projectService.allProjects
            model.projectParameter = ProjectSelectionService.PROJECT_SELECTION_PARAMETER
        }
        return true
    }

    @Override
    void afterView() {
        // no-op
    }
}
