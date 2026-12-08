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
package de.dkfz.tbi.otp

import grails.gorm.transactions.Transactional
import groovy.transform.CompileDynamic
import org.springframework.security.access.prepost.PreAuthorize

import de.dkfz.tbi.otp.ngsdata.*
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.workflow.TriggerWorkflowsService

import java.util.regex.Pattern

@Transactional
@PreAuthorize("hasRole('ROLE_OPERATOR')")
class SearchSeqTrackService {

    /**
     * The characters matched by the JavaScript {@code \s}. The Java {@code \s} only matches ASCII whitespace,
     * so the Unicode spaces (no-break space, em space, zero width no-break space, ...) are listed explicitly.
     */
    private static final String WHITESPACE = /\s\u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000\uFEFF/

    /** Same separators as {@code $.otp.parseDelimitedStringToArray} in otp.js: whitespace, comma and semicolon. */
    private static final Pattern DELIMITERS = ~"[${WHITESPACE},;]+"

    private static final Pattern BLANK_LINE = ~"[${WHITESPACE}]*"

    private static final int MULTI_INPUT_FIELD_COUNT = 5

    TriggerWorkflowsService triggerWorkflowsService

    /**
     * Splits the input on whitespace, comma and semicolon and drops empty values, keeping the input order.
     */
    List<String> parseDelimitedList(String input) {
        if (!input?.trim()) {
            return []
        }
        return DELIMITERS.split(input.trim()).findAll() as List<String>
    }

    /**
     * Parses the multi input string: one entry per line, each line split like {@link #parseDelimitedList}.
     * Lines containing only whitespace are ignored. A line is valid if it has exactly five fields, the fourth is the name of a
     * {@link SequencingReadType} and the fifth is true or false (both in any letter case).
     * All invalid lines are reported, not only the first one.
     */
    MultiInputParseResult parseMultiInput(String input) {
        List<MultiInput> entries = []
        List<Integer> invalidLineNumbers = []

        (input ?: '').split(/\r?\n/).eachWithIndex { String line, int index ->
            if (BLANK_LINE.matcher(line).matches()) {
                return
            }
            List<String> fields = parseDelimitedList(line)
            if (fields.size() != MULTI_INPUT_FIELD_COUNT) {
                invalidLineNumbers.add(index + 1)
                return
            }
            SequencingReadType readType = SequencingReadType.getByName(fields[3])
            String singleCell = fields.last()
            if (!readType || !(singleCell.equalsIgnoreCase('true') || singleCell.equalsIgnoreCase('false'))) {
                invalidLineNumbers.add(index + 1)
                return
            }
            entries.add(new MultiInput(fields[0], fields[1], fields[2], readType, Boolean.parseBoolean(singleCell)))
        }

        return new MultiInputParseResult(entries, invalidLineNumbers)
    }

    @CompileDynamic
    Set<SeqTrack> getAllSeqTracksByProjectAndSeqTypes(Project project, Set<SeqType> seqTypes) {
        if (!(project && seqTypes)) {
            throw new IllegalArgumentException("Invalid inputs: project and seqTypes must be specified")
        }

        return SeqTrack.withCriteria {
            sample {
                individual {
                    eq('project', project)
                }
            }
            'in'("seqType", seqTypes)
        }
    }

    @CompileDynamic
    Set<SeqTrack> getAllSeqTracksByIndividualsAndSeqTypes(Set<Individual> individuals, Set<SeqType> seqTypes) {
        if (!(individuals && seqTypes)) {
            throw new IllegalArgumentException("Invalid inputs: Pids and seqTypes must be specified")
        }

        return SeqTrack.withCriteria {
            sample {
                'in'('individual', individuals)
            }
            'in'("seqType", seqTypes)
        }
    }

    @CompileDynamic
    Set<SeqTrack> getAllSeqTracksByIlseSubmissions(Set<IlseSubmission> ilseSubmissions) {
        if (!ilseSubmissions) {
            throw new IllegalArgumentException("Invalid inputs: Ilse submissions must be specified")
        }

        return SeqTrack.withCriteria {
            'in'("ilseSubmission", ilseSubmissions)
        }
    }

    @CompileDynamic
    Set<SeqTrack> getAllSeqTracksByLaneIds(Set<Long> laneIds) {
        if (!laneIds) {
            throw new IllegalArgumentException("Invalid inputs: Lane Ids must be specified")
        }

        return SeqTrack.withCriteria {
            'in'('id', laneIds)
        }
    }

    Map<String, Object> projectSeqTrack(SeqTrack seqTrack) {
        return [
                id              : seqTrack.id,
                project         : seqTrack.project.displayName,
                individual      : seqTrack.individual.displayName,
                sampleType      : seqTrack.sampleType.displayName,
                seqType         : seqTrack.seqType?.toString(),
                lane            : seqTrack.laneId,
                run             : seqTrack.runId,
                ilseId          : seqTrack.ilseId,
                withdrawn       : seqTrack.withdrawn,
                libPrepkit      : seqTrack.libraryPreparationKit ? seqTrack.libraryPreparationKit.name : '',
                seqPlatform     : seqTrack.seqPlatform?.fullName,
                seqPlatformGroup: seqTrack.seqPlatformGroup?.toString(),
                species         : seqTrack.individual.species.displayName,
                mixedInSpecies  : seqTrack.sample.mixedInSpecies*.displayName.join(', '),
                bamIds          : triggerWorkflowsService.getBamFiles([seqTrack.id])*.id.join(', '),
        ]
    }
}
