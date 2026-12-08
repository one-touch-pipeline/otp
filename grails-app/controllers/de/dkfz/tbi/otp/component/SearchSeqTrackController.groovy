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
package de.dkfz.tbi.otp.component

import grails.converters.JSON
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize

import de.dkfz.tbi.otp.MultiInput
import de.dkfz.tbi.otp.MultiInputParseResult
import de.dkfz.tbi.otp.ProjectSelectionService
import de.dkfz.tbi.otp.SearchExternallyProcessedBamFileService
import de.dkfz.tbi.otp.SearchSeqTrackService
import de.dkfz.tbi.otp.dataprocessing.ExternallyProcessedBamFile
import de.dkfz.tbi.otp.ngsdata.*
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.workflow.TriggerWorkflowsService

/**
 * Action handler to search seqTracks and BAM files for the trigger workflows page.
 * Each action reads the following form parameters:
 * <ul>
 * <li>{@code searchSeqTrackByProjectSeqType}: {@code seqTypes[]}, the seqType IDs; the project is the selected project</li>
 * <li>{@code searchSeqTrackByPidSeqType}: {@code input}, the PIDs, and {@code seqTypes[]}, the seqType IDs</li>
 * <li>{@code searchSeqTrackBySeqTrackId}: {@code input}, the seqTrack IDs</li>
 * <li>{@code searchSeqTrackByIlseNumber}: {@code input}, the ILSe numbers</li>
 * <li>{@code searchSeqTrackByBamId}: {@code input}, the BAM IDs</li>
 * <li>{@code searchSeqTrackByMultiInput}: {@code input}, one line per PID, sample type, seqType,
 * sequencing read type and single cell flag</li>
 * </ul>
 *
 * <p>All actions are POST, so big inputs do not hit the URL length limit. {@code input} is the text box
 * content, sent unsplit and split by {@link SearchSeqTrackService}, so the number of request parameters
 * does not grow with the input. {@code seqTypes[]} is repeated once per selected seqType.
 *
 * <p>Each action redirects to the action given by the parameters 'redirect[controller]' and 'redirect[action]'.
 */
@PreAuthorize("hasRole('ROLE_OPERATOR')")
class SearchSeqTrackController {

    ProjectSelectionService projectSelectionService
    SearchSeqTrackService searchSeqTrackService
    SeqTrackService seqTrackService
    TriggerWorkflowsService triggerWorkflowsService
    SearchExternallyProcessedBamFileService searchExternallyProcessedBamFileService

    static final String PARAM_KEY_INPUT = 'input'
    static final String PARAM_KEY_SEQTYPES = 'seqTypes[]'

    static allowedMethods = [
            searchSeqTrackByProjectSeqType: "POST",
            searchSeqTrackByPidSeqType    : "POST",
            searchSeqTrackBySeqTrackId    : "POST",
            searchSeqTrackByIlseNumber    : "POST",
            searchSeqTrackByMultiInput    : "POST",
            searchSeqTrackByBamId         : "POST",
    ]

    JSON searchSeqTrackByProjectSeqType() {
        Project project = projectSelectionService.selectedProject

        Set<Long> seqTypeIds = getListParam(PARAM_KEY_SEQTYPES).collect { it as long }

        Set<SeqType> seqTypes = SeqType.getAll(seqTypeIds)

        Set<SeqTrack> seqTracks = searchSeqTrackService.getAllSeqTracksByProjectAndSeqTypes(project, seqTypes)

        Set<ExternallyProcessedBamFile> extBamFiles = searchExternallyProcessedBamFileService.
                getAllExternallyProcessedBamFilesByProjectAndSeqTypes(project, seqTypes)

        return redirectHelper(params, seqTracks, extBamFiles, null)
    }

    JSON searchSeqTrackByPidSeqType() {
        Set<String> pids = inputList as Set<String>

        Set<Individual> individuals = Individual.findAll {
            pid in pids
        }

        if (!individuals) {
            response.status = HttpStatus.NOT_FOUND.value()
            return render([error: HttpStatus.NOT_FOUND.reasonPhrase, message: g.message(code: "triggerWorkflows.error.noIndividuals") as String] as JSON)
        }

        Set<Long> seqTypeIds = getListParam(PARAM_KEY_SEQTYPES).collect { it as long }

        Set<SeqType> seqTypes = SeqType.getAll(seqTypeIds)

        Set<SeqTrack> seqTracks = searchSeqTrackService.getAllSeqTracksByIndividualsAndSeqTypes(individuals, seqTypes)
        Set<ExternallyProcessedBamFile> extBamFiles = searchExternallyProcessedBamFileService.
                getAllExternallyProcessedBamFilesByIndividualsAndSeqTypes(individuals, seqTypes)

        Set<String> missingItems = (pids as Set) - individuals*.pid
        return redirectHelper(params, seqTracks, extBamFiles, missingItems ?: null)
    }

    JSON searchSeqTrackBySeqTrackId() {
        Set<Long> seqTrackIds
        try {
            seqTrackIds = inputList.collect { it as long }
        } catch (NumberFormatException ex) {
            response.status = HttpStatus.BAD_REQUEST.value()
            return render([error: HttpStatus.BAD_REQUEST.reasonPhrase, message: ex.message] as JSON)
        }

        if (!seqTrackIds) {
            response.status = HttpStatus.NOT_FOUND.value()
            return render([error: HttpStatus.NOT_FOUND.reasonPhrase, message: g.message(code: "triggerWorkflows.error.noSeqTrackIds") as String] as JSON)
        }

        Set<SeqTrack> seqTracks = SeqTrack.getAll(seqTrackIds).findAll()

        Set<String> missingItems = (seqTrackIds - seqTracks*.id)*.toString()
        return redirectHelper(params, seqTracks, [], missingItems ?: null)
    }

    JSON searchSeqTrackByBamId() {
        Set<Long> bamIds
        try {
            bamIds = inputList.collect { it as long }
        } catch (NumberFormatException ex) {
            response.status = HttpStatus.BAD_REQUEST.value()
            return render([error: HttpStatus.BAD_REQUEST.reasonPhrase, message: ex.message] as JSON)
        }

        if (!bamIds) {
            response.status = HttpStatus.NOT_FOUND.value()
            return render([error: HttpStatus.NOT_FOUND.reasonPhrase, message: g.message(code: "triggerWorkflows.error.noLanes.bam") as String] as JSON)
        }

        Set<SeqTrack> seqTracks = triggerWorkflowsService.getSeqTracksByBamIds(bamIds)
        Set<ExternallyProcessedBamFile> extBamFiles = triggerWorkflowsService.getExternalBamFiles(bamIds)

        Set<String> missingItems = (bamIds - triggerWorkflowsService.getBamFiles(seqTracks*.id)*.id - extBamFiles*.id)*.toString()
        return redirectHelper(params, seqTracks, extBamFiles, missingItems ?: null)
    }

    JSON searchSeqTrackByIlseNumber() {
        Set<Long> ilseNumbers
        try {
            ilseNumbers = inputList.collect { it as int }
        } catch (NumberFormatException ex) {
            response.status = HttpStatus.BAD_REQUEST.value()
            return render([error: HttpStatus.BAD_REQUEST.reasonPhrase, message: ex.message] as JSON)
        }

        Set<IlseSubmission> ilseSubmissions = IlseSubmission.findAll {
            ilseNumber in ilseNumbers
        }

        if (!ilseSubmissions) {
            response.status = HttpStatus.NOT_FOUND.value()
            return render([error: HttpStatus.NOT_FOUND.reasonPhrase, message: g.message(code: "triggerWorkflows.error.noIlseSubmissions") as String] as JSON)
        }

        Set<SeqTrack> seqTracks = searchSeqTrackService.getAllSeqTracksByIlseSubmissions(ilseSubmissions)

        Set<String> missingItems = (ilseNumbers - ilseSubmissions*.ilseNumber)*.toString()
        return redirectHelper(params, seqTracks, [], missingItems ?: null)
    }

    JSON searchSeqTrackByMultiInput() {
        MultiInputParseResult parseResult = searchSeqTrackService.parseMultiInput(params[PARAM_KEY_INPUT] as String)

        if (parseResult.invalidLineNumbers) {
            response.status = HttpStatus.BAD_REQUEST.value()
            return render([
                    error  : HttpStatus.BAD_REQUEST.reasonPhrase,
                    message: g.message(code: "triggerWorkflows.error.invalidMultiInputLines", args: [parseResult.invalidLineNumbers.join(', ')]) as String,
            ] as JSON)
        }

        Set<String> errorMessages = []
        Set<String> missingItems = []
        Set<ExternallyProcessedBamFile> extBamFiles = []

        // duplicated lines are searched once
        Set<MultiInput> distinctEntries = new LinkedHashSet<>(parseResult.entries)
        Set<SeqTrack> seqTracks = distinctEntries.collectMany { MultiInput multiInput ->
            try {
                List<SeqTrack> foundSeqTracks = seqTrackService.getSeqTracksByMultiInput(
                        multiInput.pid, multiInput.sampleType, multiInput.seqType, multiInput.readType.name(), multiInput.singleCell
                )
                List<ExternallyProcessedBamFile> foundExternallyProcessedBamFiles = searchExternallyProcessedBamFileService.
                        getExternallyProcessedBamFilesByMultiInput(
                                multiInput.pid, multiInput.sampleType, multiInput.seqType, multiInput.readType.name(), multiInput.singleCell
                        )

                if (!foundSeqTracks && !foundExternallyProcessedBamFiles) {
                    missingItems.add(multiInput.inputText)
                }

                extBamFiles.addAll(foundExternallyProcessedBamFiles)

                return foundSeqTracks
            } catch (AssertionError e) {
                errorMessages.add(e.message)
                return []
            }
        }.toSet()

        if (errorMessages) {
            response.status = HttpStatus.BAD_REQUEST.value()
            return render([error: HttpStatus.BAD_REQUEST.reasonPhrase, message: errorMessages] as JSON)
        }

        return redirectHelper(params, seqTracks, extBamFiles.findAll(), missingItems.size() > 0 ? missingItems : null)
    }

    private def redirectHelper(Map params, Collection<SeqTrack> seqTracks, Collection<ExternallyProcessedBamFile> extBamFiles, Set<String> message) {
        flash.extBamFileIds = extBamFiles*.id
        flash.seqTrackIds = seqTracks*.id
        flash.message = message

        redirect(
                controller: params['redirect[controller]'],
                action: params['redirect[action]'],
        )
    }

    private List<String> getInputList() {
        return searchSeqTrackService.parseDelimitedList(params[PARAM_KEY_INPUT] as String)
    }

    private List<Object> getListParam(String param) {
        return (params[param].getClass().isArray() ? params[param] : [params[param]]) as List<Object>
    }
}
