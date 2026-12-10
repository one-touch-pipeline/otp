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
package de.dkfz.tbi.otp.workflow.restartHandler

import org.springframework.beans.factory.annotation.Autowired
import spock.lang.Unroll

import de.dkfz.tbi.otp.AbstractIntegrationSpecWithoutRollbackAnnotation
import de.dkfz.tbi.otp.dataprocessing.ProcessingOption
import de.dkfz.tbi.otp.domainFactory.workflowSystem.WorkflowSystemDomainFactory
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.utils.SessionUtils
import de.dkfz.tbi.otp.workflowExecution.JobService
import de.dkfz.tbi.otp.workflowExecution.LogService
import de.dkfz.tbi.otp.workflowExecution.WorkflowRun
import de.dkfz.tbi.otp.workflowExecution.WorkflowStep
import de.dkfz.tbi.otp.workflowExecution.log.WorkflowMessageLog

/**
 * Runs an automatic {@link WorkflowJobErrorDefinition.Action#RESTART_JOB} inside an outer transaction, as
 * {@link de.dkfz.tbi.otp.workflowExecution.JobScheduler} does when a job fails. The restart locks the workflow run and
 * its steps; a log entry written in a new transaction while these locks are held, waits for them forever (otp-3131).
 * On PostgreSQL, the short lock_timeout of the test environment turns such a wait into a failure.
 */
class AutoRestartActionServiceIntegrationSpec extends AbstractIntegrationSpecWithoutRollbackAnnotation implements WorkflowSystemDomainFactory {

    @Autowired
    JobService jobService

    @Autowired
    LogService logService

    AutoRestartActionService service

    void setup() {
        service = new AutoRestartActionService(
                jobService: jobService,
                logService: logService,
                errorNotificationService: Mock(ErrorNotificationService),
        )
    }

    void "handleActionAndSendMail, when RESTART_JOB succeeds, then the job is restarted and the log entry is persisted"() {
        given:
        WorkflowStep failedStep = createFailedStep(Project.State.OPEN, true)

        when:
        restartJobInOuterTransaction(failedStep)

        then:
        1 * service.errorNotificationService.send(_, WorkflowJobErrorDefinition.Action.RESTART_JOB, _, [])
        SessionUtils.withTransaction {
            WorkflowRun run = WorkflowRun.get(failedStep.workflowRun.id)
            return [run.state, run.workflowSteps.last().state, run.workflowSteps.last().restartedFrom?.id]
        } == [WorkflowRun.State.RUNNING_OTP, WorkflowStep.State.CREATED, failedStep.id]
        logMessages == ["Create restarted job"]
    }

    @Unroll
    void "handleActionAndSendMail, when RESTART_JOB is rejected for #rejection, then the failure log entry is persisted"() {
        given:
        WorkflowStep failedStep = createFailedStep(projectState, jobCanBeRestarted)

        when:
        restartJobInOuterTransaction(failedStep)

        then:
        1 * service.errorNotificationService.send(_, WorkflowJobErrorDefinition.Action.STOP, "STOP, since job restart failed", [])
        SessionUtils.withTransaction {
            WorkflowRun.get(failedStep.workflowRun.id).state
        } == WorkflowRun.State.FAILED
        logMessages.size() == 1
        logMessages.first().startsWith("Fail to restart job")

        where:
        rejection               | projectState           | jobCanBeRestarted
        "an archived project"   | Project.State.ARCHIVED | true
        "a deleted project"     | Project.State.DELETED  | true
        "a non-restartable job" | Project.State.OPEN     | false
    }

    private WorkflowStep createFailedStep(Project.State projectState, boolean jobCanBeRestarted) {
        return SessionUtils.withTransaction {
            findOrCreateProcessingOption(ProcessingOption.OptionName.OTP_SYSTEM_USER, "SYSTEM")
            WorkflowRun run = createWorkflowRun(
                    state: WorkflowRun.State.FAILED,
                    jobCanBeRestarted: jobCanBeRestarted,
                    project: createProject(state: projectState),
            )
            return createWorkflowStep(workflowRun: run, state: WorkflowStep.State.FAILED, workflowError: createWorkflowError())
        }
    }

    private void restartJobInOuterTransaction(WorkflowStep failedStep) {
        SessionUtils.withTransaction {
            WorkflowStep step = WorkflowStep.get(failedStep.id)
            service.handleActionAndSendMail(step, [], WorkflowJobErrorDefinition.Action.RESTART_JOB, step.beanName)
        }
    }

    private List<String> getLogMessages() {
        return SessionUtils.withTransaction {
            WorkflowMessageLog.list(sort: 'id')*.message
        }
    }
}
