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

import grails.async.Promise
import spock.lang.Specification

import de.dkfz.tbi.otp.dataprocessing.ProcessingOption
import de.dkfz.tbi.otp.dataprocessing.ProcessingOptionService
import de.dkfz.tbi.otp.workflow.WorkflowCreateState
import de.dkfz.tbi.otp.workflowExecution.WorkflowSystemService

import java.util.concurrent.TimeUnit

class RegisterDataSetSchedulerSpec extends Specification {

    private static class RecordingRegisterDataSetScheduler extends RegisterDataSetScheduler {
        List<Long> asyncCalls = []

        @Override
        protected Promise<Void> registerDataSetsAsync(long registerDataSetId) {
            asyncCalls << registerDataSetId
            return null
        }
    }

    RecordingRegisterDataSetScheduler scheduler
    RegisterDataSetService registerDataSetService
    ProcessingOptionService processingOptionService
    WorkflowSystemService workflowSystemService

    void setup() {
        registerDataSetService = Mock(RegisterDataSetService)
        processingOptionService = Mock(ProcessingOptionService)
        workflowSystemService = Mock(WorkflowSystemService)

        scheduler = new RecordingRegisterDataSetScheduler()
        scheduler.registerDataSetService = registerDataSetService
        scheduler.processingOptionService = processingOptionService
        scheduler.workflowSystemService = workflowSystemService
    }

    void "scheduleRegisterDataSet does nothing if the job system is disabled"() {
        when:
        scheduler.scheduleRegisterDataSet()

        then:
        1 * workflowSystemService.enabled >> false
        1 * registerDataSetService.nextWaitingRegisterDataSet() >> null
        0 * registerDataSetService._
        scheduler.asyncCalls.empty
    }

    void "scheduleRegisterDataSet does nothing if it is already at the configured parallel data set limit"() {
        when:
        scheduler.scheduleRegisterDataSet()

        then:
        1 * workflowSystemService.enabled >> true
        1 * registerDataSetService.nextWaitingRegisterDataSet() >> Mock(RegisterDataSet) {
            getId() >> 7L
        }
        1 * processingOptionService.findOptionAsInteger(ProcessingOption.OptionName.REGISTER_DATA_SET_MAX_PARALLEL) >> 5
        1 * registerDataSetService.countProcessingRegisterDataSets() >> 5
        0 * registerDataSetService.updateState(_, _)
        scheduler.asyncCalls.empty
    }

    void "scheduleRegisterDataSet does nothing if nothing is waiting"() {
        when:
        scheduler.scheduleRegisterDataSet()

        then:
        1 * workflowSystemService.enabled >> true
        1 * registerDataSetService.nextWaitingRegisterDataSet() >> null
        0 * registerDataSetService.countProcessingRegisterDataSets()
        0 * registerDataSetService.updateState(_, _)
        scheduler.asyncCalls.empty
    }

    void "scheduleRegisterDataSet marks the found entry as PROCESSING and triggers the async registration"() {
        given:
        RegisterDataSet registerDataSet = Mock(RegisterDataSet) {
            getId() >> 7L
        }

        when:
        scheduler.scheduleRegisterDataSet()

        then:
        1 * workflowSystemService.enabled >> true
        1 * registerDataSetService.nextWaitingRegisterDataSet() >> registerDataSet
        1 * processingOptionService.findOptionAsInteger(ProcessingOption.OptionName.REGISTER_DATA_SET_MAX_PARALLEL) >> 5
        1 * registerDataSetService.countProcessingRegisterDataSets() >> 0
        1 * registerDataSetService.updateState(7L, WorkflowCreateState.PROCESSING)
        scheduler.asyncCalls == [7L]
    }

    void "registerDataSetsTask only registers the data sets when it succeeds"() {
        when:
        scheduler.registerDataSetsTask(7L)

        then:
        1 * registerDataSetService.registerDataSets(7L)
        0 * registerDataSetService.sendRegisterErrorMail(_, _)
        0 * registerDataSetService.updateState(_, _)
    }

    void "registerDataSetsTask sets the state to FAILED and sends the error mail when the registration fails"() {
        given:
        RuntimeException exception = new RuntimeException("failure")

        when:
        scheduler.registerDataSetsTask(7L)

        then:
        1 * registerDataSetService.registerDataSets(7L) >> { throw exception }
        1 * registerDataSetService.updateState(7L, WorkflowCreateState.FAILED)
        1 * registerDataSetService.sendRegisterErrorMail(7L, exception)
    }

    void "registerDataSetsTask, when setting the state to FAILED doesn't work, still sends the error mail and then rethrows the exception"() {
        given:
        IllegalStateException registrationException = new IllegalStateException("failure")
        IllegalStateException stateException = new IllegalStateException("state")

        when:
        scheduler.registerDataSetsTask(7L)

        then:
        1 * registerDataSetService.registerDataSets(7L) >> { throw registrationException }
        1 * registerDataSetService.updateState(7L, WorkflowCreateState.FAILED) >> { throw stateException }
        1 * registerDataSetService.sendRegisterErrorMail(7L, registrationException)
        IllegalStateException thrown = thrown()
        thrown.is(stateException)
    }

    void "registerDataSetsTask, when sending the error mail fails, rethrows the failure of the mail"() {
        given:
        IllegalStateException mailException = new IllegalStateException("mail")

        when:
        scheduler.registerDataSetsTask(7L)

        then:
        1 * registerDataSetService.registerDataSets(7L) >> { throw new IllegalStateException("failure") }
        1 * registerDataSetService.updateState(7L, WorkflowCreateState.FAILED)
        1 * registerDataSetService.sendRegisterErrorMail(7L, _) >> { throw mailException }
        IllegalStateException thrown = thrown()
        thrown.is(mailException)
    }

    void "registerDataSetsAsync runs the registration in the returned promise"() {
        given:
        RegisterDataSetScheduler realScheduler = new RegisterDataSetScheduler(registerDataSetService: registerDataSetService)

        when:
        Promise<Void> promise = realScheduler.registerDataSetsAsync(7L)
        promise.get(10, TimeUnit.SECONDS)

        then:
        1 * registerDataSetService.registerDataSets(7L)
        0 * registerDataSetService.updateState(_, _)
        0 * registerDataSetService.sendRegisterErrorMail(_, _)
    }

    void "registerDataSetsAsync, when the registration fails, sets the state to FAILED and sends the error mail in the promise"() {
        given:
        RegisterDataSetScheduler realScheduler = new RegisterDataSetScheduler(registerDataSetService: registerDataSetService)
        IllegalStateException exception = new IllegalStateException("failure")

        when:
        realScheduler.registerDataSetsAsync(7L).get(10, TimeUnit.SECONDS)

        then:
        1 * registerDataSetService.registerDataSets(7L) >> { throw exception }
        1 * registerDataSetService.updateState(7L, WorkflowCreateState.FAILED)
        1 * registerDataSetService.sendRegisterErrorMail(7L, exception)
    }

    void "scheduleDeleteOldRegisterDataSets does nothing if the job system is disabled"() {
        when:
        scheduler.scheduleDeleteOldRegisterDataSets()

        then:
        1 * workflowSystemService.enabled >> false
        0 * registerDataSetService._
    }

    void "scheduleDeleteOldRegisterDataSets deletes with the delay of 28 days"() {
        when:
        scheduler.scheduleDeleteOldRegisterDataSets()

        then:
        1 * workflowSystemService.enabled >> true
        1 * registerDataSetService.deleteOldRegisterDataSets(28)
    }
}
