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
import org.hibernate.SessionFactory
import org.springframework.beans.factory.annotation.Autowired
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.TestCase
import de.dkfz.tbi.otp.domainFactory.dataimport.DataImportDomainFactory
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.utils.validation.ImmutablePropertyValidator
import de.dkfz.tbi.otp.workflow.WorkflowCreateState
import de.dkfz.tbi.otp.workflowExecution.ProcessingPriority

@Rollback
@Integration
class RegisterDataSetIntegrationSpec extends Specification implements DataImportDomainFactory {

    @Autowired
    SessionFactory sessionFactory

    /**
     * A saved import request loaded in a new session, so that its projects are a loaded Hibernate collection.
     * If detached, the import request and its projects are loaded and afterwards removed from the session.
     */
    private RegisterDataSet reloadedRegisterDataSet(boolean detached) {
        RegisterDataSet registerDataSet = createRegisterDataSet()
        sessionFactory.currentSession.flush()
        sessionFactory.currentSession.clear()
        RegisterDataSet reloaded = RegisterDataSet.get(registerDataSet.id)
        if (detached) {
            reloaded.projects.size()
            reloaded.ticket.ticketNumber
            reloaded.dataTypeVersion.dataType.name
            sessionFactory.currentSession.evict(reloaded)
        }
        return reloaded
    }

    void "save, when the fixed columns are changed, then the changes are not written to the database"() {
        given:
        RegisterDataSet registerDataSet = createRegisterDataSet()
        Ticket originalTicket = registerDataSet.ticket
        DataTypeVersion originalVersion = registerDataSet.dataTypeVersion
        ProcessingPriority originalPriority = registerDataSet.priority
        String originalJson = registerDataSet.rawJsonData
        // created before the changes, since saving them flushes the session, which validates the changed import request
        Ticket otherTicket = createTicket()
        DataTypeVersion otherVersion = createDataTypeVersion()
        ProcessingPriority otherPriority = createProcessingPriority()

        when:
        registerDataSet.ticket = otherTicket
        registerDataSet.dataTypeVersion = otherVersion
        registerDataSet.priority = otherPriority
        registerDataSet.rawJsonData = '{"other": "request"}'
        registerDataSet.save(validate: false, flush: true)
        sessionFactory.currentSession.clear()

        then:
        RegisterDataSet reloaded = RegisterDataSet.get(registerDataSet.id)
        reloaded.ticket.id == originalTicket.id
        reloaded.dataTypeVersion.id == originalVersion.id
        reloaded.priority.id == originalPriority.id
        reloaded.rawJsonData == originalJson
    }

    void "save, when the state is changed, then the change is written to the database"() {
        given:
        RegisterDataSet registerDataSet = createRegisterDataSet()

        when:
        registerDataSet.state = WorkflowCreateState.PROCESSING
        registerDataSet.save(flush: true)
        sessionFactory.currentSession.clear()

        then:
        RegisterDataSet.get(registerDataSet.id).state == WorkflowCreateState.PROCESSING
    }

    @Unroll
    void "validate, when #property of a saved import request is changed (detached: #detached), then it is invalid"() {
        given:
        RegisterDataSet registerDataSet = reloadedRegisterDataSet(detached)
        Object newValue = value()

        when:
        registerDataSet[property] = newValue

        then:
        TestCase.assertAtLeastExpectedValidateError(registerDataSet, property, ImmutablePropertyValidator.CHANGED, rejected ? newValue : null)

        where:
        property          | detached | rejected | value
        'ticket'          | false    | true     | { -> createTicket() }
        'ticket'          | true     | true     | { -> createTicket() }
        'dataTypeVersion' | false    | true     | { -> createDataTypeVersion() }
        'dataTypeVersion' | true     | true     | { -> createDataTypeVersion() }
        'priority'        | false    | true     | { -> createProcessingPriority() }
        'priority'        | true     | true     | { -> createProcessingPriority() }
        'projects'        | false    | true     | { -> [createProject()] as Set<Project> }
        'projects'        | true     | true     | { -> [createProject()] as Set<Project> }
        // no rejected value for rawJsonData, see the constraint
        'rawJsonData'     | false    | false    | { -> '{"other": "request"}' }
        'rawJsonData'     | true     | false    | { -> '{"other": "request"}' }
    }

    @Unroll
    void "validate, when a project of a saved import request is #name (detached: #detached), then it is invalid"() {
        given:
        RegisterDataSet registerDataSet = reloadedRegisterDataSet(detached)
        Project otherProject = createProject()

        when:
        change(registerDataSet, otherProject)

        then:
        TestCase.assertValidateError(registerDataSet, 'projects', ImmutablePropertyValidator.CHANGED, registerDataSet.projects)

        where:
        name      | detached | change
        'added'   | false    | { RegisterDataSet r, Project p -> r.addToProjects(p) }
        'added'   | true     | { RegisterDataSet r, Project p -> r.addToProjects(p) }
        'removed' | false    | { RegisterDataSet r, Project p -> r.projects.remove(r.projects.first()); r.addToProjects(p) }
        'removed' | true     | { RegisterDataSet r, Project p -> r.projects.remove(r.projects.first()); r.addToProjects(p) }
    }

    @Unroll
    void "validate, when only the state of a saved import request is changed (detached: #detached), then it is valid"() {
        given:
        RegisterDataSet registerDataSet = reloadedRegisterDataSet(detached)

        when:
        registerDataSet.state = WorkflowCreateState.PROCESSING

        then:
        registerDataSet.validate()

        where:
        detached << [false, true]
    }
}
