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
package de.dkfz.tbi.otp.ngsdata

import grails.converters.JSON
import groovy.json.JsonSlurper
import groovy.transform.TupleConstructor
import org.apache.http.entity.ContentType
import org.springframework.security.access.prepost.PreAuthorize

import de.dkfz.tbi.otp.dataCorrection.DataSwapService
import de.dkfz.tbi.otp.ngsdata.taxonomy.*
import de.dkfz.tbi.otp.ngsqc.FastqcResultsService
import de.dkfz.tbi.otp.project.ProjectService
import de.dkfz.tbi.otp.security.SecurityService
import de.dkfz.tbi.otp.utils.*

@PreAuthorize('isFullyAuthenticated()')
class SequenceController {
    SeqTrackService seqTrackService
    ProjectService projectService
    FastqcResultsService fastqcResultsService
    RawSequenceFileService rawSequenceFileService
    SecurityService securityService
    DataSwapService dataSwapService

    static allowedMethods = [
            index             : "GET",
            dataTableSource   : "POST",
            exportAll         : "GET",
            sampleSwapTemplate: "GET",
            ghgaExport        : "GET",
    ]

    def index() {
        List<SeqType> seqTypes = SeqType.list(sort: "name", order: "asc")
        return [
                tableHeader           : (SequenceColumn.values() - SequenceColumn.WITHDRAWN)*.message,
                sampleTypes           : SampleType.list(sort: "name", order: "asc"),
                seqTypes              : seqTypes*.displayName.unique(),
                libraryLayouts        : seqTypes*.libraryLayout.unique(),
                seqCenters            : SeqCenter.list(sort: "name", order: "asc"),
                libraryPreparationKits: LibraryPreparationKit.list(sort: "name", order: "asc").name,
                antibodyTargets       : AntibodyTarget.list(sort: "name", order: "asc"),
                showRunLinks          : securityService.hasCurrentUserAdministrativeRoles(),
                filterTree            : [
                        [name : 'projectSelection', msgcode: 'sequence.search.project',
                         type : 'LIST', from: projectService.allProjects,
                         value: 'displayName', key: 'id'],
                        [name: 'individualSearch', msgcode: 'sequence.search.individual',
                         type: 'TEXT'],
                        [name: 'sampleNameSearch', msgcode: 'sequence.search.sampleName',
                         type: 'TEXT'],
                        [name : 'sampleTypeSelection', msgcode: 'sequence.search.sample',
                         type : 'LIST', from: SampleType.list(sort: "name", order: "asc"),
                         value: 'name', key: 'id'],
                        [name: 'seqTypeSelection', msgcode: 'sequence.search.seqType',
                         type: 'LIST', from: seqTypes*.displayName.unique()],
                        [name: 'ilseIdSearch', msgcode: 'sequence.search.ilse',
                         type: 'TEXT'],
                        [name: 'libraryLayoutSelection', msgcode: 'sequence.search.sequencingReadType',
                         type: 'LIST', from: seqTypes*.libraryLayout.unique()],
                        [name: 'singleCell', msgcode: 'sequence.search.singleCell',
                         type: 'LIST', from: [true, false]],
                        [name: 'libraryPreparationKitSelection', msgcode: 'sequence.search.libPrepKit',
                         type: 'LIST', from: LibraryPreparationKit.list(sort: "name", order: "asc")],
                        [name : 'antibodyTargetSelection', msgcode: 'sequence.search.antibodyTarget',
                         type : 'LIST', from: AntibodyTarget.list(sort: "name", order: "asc"),
                         value: 'name', key: 'name'],
                        [name : 'seqCenterSelection', msgcode: 'sequence.search.seqCenter',
                         type : 'LIST', from: SeqCenter.list(sort: "name", order: "asc"),
                         value: 'name', key: 'id'],
                        [name: 'runSearch', msgcode: 'sequence.search.run',
                         type: 'TEXT'],
                        [name : 'speciesCommonNameSearch', msgcode: 'sequence.search.speciesCommonName',
                         type : 'LIST', from: SpeciesCommonName.list().sort { it.name },
                         value: 'name', key: 'name'],
                        [name : 'scientificNameSearch', msgcode: 'sequence.search.scientificName',
                         type : 'LIST', from: Species.list().sort { it.scientificName },
                         value: 'scientificName', key: 'scientificName'],
                        [name : 'strainSearch', msgcode: 'sequence.search.strain',
                         type : 'LIST', from: Strain.list().sort { it.name },
                         value: 'name', key: 'name'],
                ],
        ]
    }

    def dataTableSource(DataTableCommand cmd) {
        LogUsedTimeUtils.logUsedTimeStartEnd(log, "Fetching sequences") {
            Map dataToRender = cmd.dataToRender()

            SequenceFiltering filtering = SequenceFiltering.fromJSON(params.filtering)

            dataToRender.iTotalRecords = seqTrackService.countSequences(filtering)
            dataToRender.iTotalDisplayRecords = dataToRender.iTotalRecords

            List<Sequence> sequences = seqTrackService.listSequences(cmd.iDisplayStart, cmd.iDisplayLength, cmd.sortOrder,
                    SequenceColumn.fromDataTable(cmd.iSortCol_0), filtering)

            Map<Long, List<RawSequenceFile>> seqTrackIdRawSequenceFileMap
            List<RawSequenceFile> rawSequenceFiles
            LogUsedTimeUtils.logUsedTimeStartEnd(log, "  Find fastQC files") {
                rawSequenceFiles = sequences ? fastqcResultsService.fastQCFiles(sequences) : []
                seqTrackIdRawSequenceFileMap = rawSequenceFiles.groupBy {
                    it.seqTrack.id
                }
            }

            // need to add an additional field to the sequences
            // if added as dynamic property, it is not included during the JSON conversion
            // because of that, we just copy all properties into a map
            LogUsedTimeUtils.logUsedTimeStartEnd(log, "  Adding additional data to sequences") {
                sequences.each { Sequence seq ->
                    Map data = [:]
                    seq.properties.each {
                        data.put(it.key, it.value)
                    }

                    // format date
                    data.importDate = TimeFormats.DATE.getFormattedDate(data.importDate as Date)

                    data.withdrawn = seq.fileWithdrawn

                    data.problemDescription = seq.problem?.description

                    data.fastQCFiles = seqTrackIdRawSequenceFileMap[seq.seqTrackId]?.sort {
                        [!it.indexFile, it.mateNumber]
                    }?.collect {
                        [
                                readName: it.readName,
                                fastqId : it.id,
                        ]
                    } ?: []
                    dataToRender.aaData << data
                }
            }

            return render(dataToRender as JSON)
        }
    }

    def exportAll(DataTableCommand cmd) {
        SequenceFiltering filtering = SequenceFiltering.fromJSON(params.filtering)
        String currentDate = TimeFormats.DATE.getFormattedDate(new Date())

        List<Sequence> sequences = seqTrackService.listSequences(0, -1, cmd.sortOrder, SequenceColumn.fromDataTable(cmd.iSortCol_0), filtering)

        String contentBody = sequences.collect { Sequence row ->
            [
                    row.projectName,
                    row.pid,
                    row.sampleTypeName,
                    row.seqTypeDisplayName,
                    row.libraryLayout,
                    row.singleCell ?: "false",
                    row.sampleName,
                    row.seqCenterName,
                    row.libraryPreparationKit,
                    row.antibodyTarget,
                    row.name,
                    row.laneId,
                    row.libraryName,
                    row.singleCellWellLabel,
                    row.ilseId,
                    row.problem?.name() ?: "",
                    row.fileExists ?: "false",
                    row.fileArchived ?: "false",
                    TimeFormats.DATE.getFormattedDate(row.importDate),
                    row.fileWithdrawn ?: "false",
                    row.speciesCommonName,
                    row.scientificName,
                    row.strain,
                    row.mixedInSpecies,
            ].collect { it ?: "" }.join(",")
        }.join("\n")
        String contentHeader = SequenceColumn.values()
                .findAll { column -> !column.hideInCsv }
                .collect { g.message(code: it.message) }
                .join(',').replaceAll("<br/?>", " ")
        String content = "${contentHeader}\n${contentBody}\n"
        response.contentType = ContentType.APPLICATION_OCTET_STREAM.mimeType
        response.setHeader("Content-disposition", "filename=Sequence_Export_" + currentDate + ".csv")
        response.outputStream << content.toString().bytes
    }

    def ghgaExport(DataTableCommand cmd) {
        SequenceFiltering filtering = SequenceFiltering.fromJSON(params.filtering)
        String timestamp = TimeFormats.DATE.getFormattedDate(new Date())

        List<Sequence> sequences = seqTrackService.listSequences(0, -1, cmd.sortOrder, SequenceColumn.fromDataTable(cmd.iSortCol_0), filtering)

        Map<List<?>, List<Sequence>> sequencesByGhgaSample = sequences.groupBy { Sequence row ->
            [row.projectName, row.pid, row.seqTypeDisplayName, row.libraryLayout, row.singleCell, row.sampleTypeName]
        }

        String contentBody = sequencesByGhgaSample.values().collect { List<Sequence> sampleSequences ->
            Sequence row = sampleSequences.first()
            boolean hasWithdrawnLanes = sampleSequences.any { it.fileWithdrawn }
            [
                    row.projectName,
                    row.pid,
                    row.seqTypeDisplayName,
                    row.libraryLayout,
                    row.singleCell ? SeqType.SINGLE_CELL_TRUE : SeqType.SINGLE_CELL_FALSE,
                    row.sampleTypeName,
                    "", // GHGA PID
                    "", // Publication PID
                    "", // Sample Name at GHGA
                    "", // Sample Name in Publication
                    "", // Sample Description
                    "", // Case
                    "", // Biological Sex
                    "", // Phenotypic Features Terms
                    "", // Phenotypic Features Ids
                    "", // Diagnosis Terms
                    "", // Diagnosis Ids
                    "", // Age at Sampling
                    "", // Organism Part
                    "", // Cell Line
                    "", // Geographical Region
                    hasWithdrawnLanes.toString(),
            ].collect { it ?: "" }.join(",")
        }.join("\n")

        String contentHeader = "Project,Patient ID,Sequence Type Name,Sequencing Read Type,Single Cell," +
                "Sample Type,GHGA PID,Publication PID,Sample Name at GHGA,Sample Name in Publication," +
                "Sample Description,Case,Biological Sex,Phenotypic Features Terms,Phenotypic Features Ids," +
                "Diagnosis Terms,Diagnosis Ids,Age at Sampling,Organism Part,Cell Line,Geographical Region,Has withdrawn lanes"
        String content = "${contentHeader}\n${contentBody}\n"
        response.contentType = ContentType.APPLICATION_OCTET_STREAM.mimeType
        response.setHeader("Content-disposition", "filename=GHGA_Export_${timestamp}.csv")
        response.outputStream << content.toString().bytes
    }

    def sampleSwapTemplate(DataTableCommand cmd) {
        SequenceFiltering filtering = SequenceFiltering.fromJSON(params.filtering)
        String currentDate = TimeFormats.DATE.getFormattedDate(new Date())

        List<Sequence> sequences = seqTrackService.listSequences(0, -1, cmd.sortOrder, SequenceColumn.fromDataTable(cmd.iSortCol_0), filtering)

        String contentBody = sequences.collect { Sequence row ->
            [
                    row.seqTrackId,
                    row.ilseId,
                    row.name,
                    row.laneId,
                    row.singleCellWellLabel,
                    row.projectName,
                    "", // projectNew
                    row.pid,
                    "", // pidNew
                    row.sampleTypeName,
                    "", // sampleTypeNew
                    row.seqTypeDisplayName,
                    "", // seqTypeNew
                    row.libraryLayout,
                    row.singleCell ?: "false", // singleCellOld
                    "", // singleCellNew placeholder (otp-2701)
                    row.sampleName,
                    "", // sampleNameNew
                    row.antibodyTarget,
                    "", // antibodyTargetNew
            ].collect { it ?: "" }.join(",")
        }.join("\n")
        String contentHeader = dataSwapService.dataSwapHeaders.join(',')
        String content = "${contentHeader}\n${contentBody}\n"
        response.contentType = ContentType.APPLICATION_OCTET_STREAM.mimeType
        response.setHeader("Content-disposition", "filename=Sample_Swap_Template_" + currentDate + ".csv")
        response.outputStream << content.toString().bytes
    }
}

@TupleConstructor
enum SequenceColumn {
    PROJECT("sequence.list.headers.project", "projectName"),
    INDIVIDUAL("sequence.list.headers.individual", "pid"),
    SAMPLE_TYPE("sequence.list.headers.sampleType", "sampleTypeName"),
    SEQ_TYPE("sequence.list.headers.seqType", "seqTypeName"),
    LIBRARY_LAYOUT("sequence.list.headers.sequencingReadType", "libraryLayout"),
    SINGLE_CELL("sequence.list.headers.singleCell", "singleCell"),
    SAMPLE_NAME("sequence.list.headers.sampleName", "sampleName"),
    SEQ_CENTER("sequence.list.headers.seqCenter", "seqCenterName"),
    LIBRARY_PREPARATION_KIT("sequence.list.headers.libPrepKit", "libraryPreparationKit"),
    ANTIBODY_TARGET("sequence.list.headers.antibodyTarget", "antibodyTarget"),
    RUN("sequence.list.headers.run", "name"),
    LANE("sequence.list.headers.lane", "laneId"),
    LIBRARY("sequence.list.headers.library", "libraryName"),
    SINGLE_CELL_WELL_LABEL('sequence.list.headers.singleCellWellLabel', 'singleCellWellLabel'),
    FASTQC("sequence.list.headers.fastqc", "fastqcState", true),
    ILSEID("sequence.list.headers.ilseId", "ilseId"),
    KNOWN_ISSUES("sequence.list.headers.warning", "problem"),
    FILE_EXISTS("sequence.list.headers.fileExists", "fileExists"),
    FILE_ARCHIVED("sequence.list.headers.fileArchived", "fileArchived"),
    IMPORT_DATE("sequence.list.headers.importDate", "importDate"),
    WITHDRAWN("sequence.list.headers.withdrawn", "withdrawn"),
    SPECIES_COMMON_NAME("sequence.list.headers.speciesCommonName", "speciesCommonName"),
    SCIENTIFIC_NAME("sequence.list.headers.scientificName", "scientificName"),
    STRAIN("sequence.list.headers.strain", "strain"),
    MIXED_IN_SPECIES("sequence.list.headers.mixedInSpecies", "mixedInSpecies"),
    DATA_FORMAT("sequence.list.headers.dataFormat", "dataFormat", true),

    final String message
    final String columnName
    final Boolean hideInCsv

    static SequenceColumn fromDataTable(int column) {
        List<SequenceColumn> cols = values().findAll { it != WITHDRAWN }
        if (column < 0 || column >= cols.size()) {
            return PROJECT
        }
        return cols[column]
    }
}

/**
 * Class describing the various filtering to do on WorkPackage.
 */
class SequenceFiltering {
    List<Long> project = []
    List<String> individual = []
    List<String> sampleName = []
    List<Long> sampleType = []
    List<String> seqType = []
    List<String> libraryLayout = []
    List<Boolean> singleCell = []
    List<Integer> ilseId = []
    List<Integer> seqCenter = []
    List<String> run = []
    List<String> libraryPreparationKit = []
    List<String> antibodyTarget = []
    List<String> speciesCommonName = []
    List<String> scientificName = []
    List<String> strain = []

    boolean enabled = false

    static SequenceFiltering fromJSON(String json) {
        SequenceFiltering filtering = new SequenceFiltering()
        if (!json) {
            return filtering
        }
        def slurper = new JsonSlurper()
        slurper.parseText(json).each {
            switch (it.type) {
                case "projectSelection":
                    if (it.value.isLong()) {
                        filtering.project << (it.value as Long)
                        filtering.enabled = true
                    }
                    break
                case "individualSearch":
                    it.value.split(",").each {
                        filtering.individual << it.trim()
                        filtering.enabled = true
                    }
                    break
                case "sampleNameSearch":
                    it.value.split(",").each {
                        filtering.sampleName << it.trim()
                        filtering.enabled = true
                    }
                    break
                case "sampleTypeSelection":
                    if (it.value.isLong()) {
                        filtering.sampleType << (it.value as Long)
                        filtering.enabled = true
                    }
                    break
                case "seqTypeSelection":
                    if (it.value) {
                        filtering.seqType << it.value
                        filtering.enabled = true
                    }
                    break
                case "ilseIdSearch":
                    it.value.split(",").each {
                        if (it) {
                            filtering.ilseId << (it as Integer)
                            filtering.enabled = true
                        }
                    }
                    break
                case "libraryLayoutSelection":
                    if (it.value) {
                        filtering.libraryLayout << it.value
                        filtering.enabled = true
                    }
                    break
                case "singleCell":
                    if (it.value) {
                        filtering.singleCell << it.value.toBoolean()
                        filtering.enabled = true
                    }
                    break
                case "seqCenterSelection":
                    if (it.value.isLong()) {
                        filtering.seqCenter << (it.value as Long)
                        filtering.enabled = true
                    }
                    break
                case "runSearch":
                    it.value.split(",").each {
                        filtering.run << it.trim()
                        filtering.enabled = true
                    }
                    break
                case "libraryPreparationKitSelection":
                    if (it.value) {
                        filtering.libraryPreparationKit << it.value
                        filtering.enabled = true
                    }
                    break
                case "antibodyTargetSelection":
                    if (it.value) {
                        filtering.antibodyTarget << it.value
                        filtering.enabled = true
                    }
                    break
                case "speciesCommonNameSearch":
                    if (it.value) {
                        filtering.speciesCommonName << it.value
                        filtering.enabled = true
                    }
                    break
                case "scientificNameSearch":
                    if (it.value) {
                        filtering.scientificName << it.value
                        filtering.enabled = true
                    }
                    break
                case "strainSearch":
                    if (it.value) {
                        filtering.strain << it.value
                        filtering.enabled = true
                    }
                    break
            }
        }
        return filtering
    }
}
