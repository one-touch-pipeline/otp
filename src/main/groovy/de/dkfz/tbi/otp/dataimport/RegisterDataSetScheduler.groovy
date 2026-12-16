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
import groovy.util.logging.Slf4j
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

import de.dkfz.tbi.otp.dataprocessing.ProcessingOptionService
import de.dkfz.tbi.otp.workflow.WorkflowCreateState
import de.dkfz.tbi.otp.workflowExecution.WorkflowSystemService

import static de.dkfz.tbi.otp.dataprocessing.ProcessingOption.OptionName
import static grails.async.Promises.task

// only triggers the RegisterDataSetService on a timer; no business logic or queries here
@Slf4j
@Component
class RegisterDataSetScheduler {

    @Autowired
    RegisterDataSetService registerDataSetService

    @Autowired
    ProcessingOptionService processingOptionService

    @Autowired
    WorkflowSystemService workflowSystemService

    // the registration runs async, since it can take a while for big import requests
    @Scheduled(fixedDelay = 60000L, initialDelay = 120000L)
    void scheduleRegisterDataSet() {
        Long registerDataSetId = registerDataSetService.nextWaitingRegisterDataSet()?.id
        if (!workflowSystemService.enabled || registerDataSetId == null || isParallelLimitReached()) {
            return
        }

        registerDataSetService.updateState(registerDataSetId, WorkflowCreateState.PROCESSING)
        registerDataSetsAsync(registerDataSetId)
    }

    private boolean isParallelLimitReached() {
        int maxParallel = processingOptionService.findOptionAsInteger(OptionName.REGISTER_DATA_SET_MAX_PARALLEL)
        return registerDataSetService.countProcessingRegisterDataSets() >= maxParallel
    }

    // only protected for testing, should not be used outside this class
    protected Promise<Void> registerDataSetsAsync(long registerDataSetId) {
        return task {
            registerDataSetsTask(registerDataSetId)
        }
    }

    // only protected for testing, should not be used outside this class
    protected void registerDataSetsTask(long registerDataSetId) {
        try {
            registerDataSetService.registerDataSets(registerDataSetId)
        } catch (Exception exception) {
            log.debug("Failed to register the data sets of RegisterDataSet ${registerDataSetId}", exception)
            try {
                registerDataSetService.updateState(registerDataSetId, WorkflowCreateState.FAILED)
            } finally {
                // sent even if setting the state fails: otherwise nobody would be informed, and the entry would stay in the state PROCESSING,
                // blocking every other RegisterDataSet of the same projects until the next restart
                registerDataSetService.sendRegisterErrorMail(registerDataSetId, exception)
            }
        }
    }

    @Scheduled(fixedDelay = 3600000L, initialDelay = 120000L)
    void scheduleDeleteOldRegisterDataSets() {
        if (workflowSystemService.enabled) {
            registerDataSetService.deleteOldRegisterDataSets(RegisterDataSetService.DELETE_OLD_DELAY_IN_DAYS)
        }
    }
}
