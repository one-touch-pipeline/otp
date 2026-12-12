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

import groovy.transform.Field

import de.dkfz.tbi.otp.TestConfigService
import de.dkfz.tbi.otp.dataprocessing.ProcessingOptionService
import de.dkfz.tbi.otp.utils.CollectionUtils
import de.dkfz.tbi.otp.workflow.alignment.roddy.panCancer.PanCancerWorkflow
import de.dkfz.tbi.otp.workflow.alignment.roddy.rna.RnaAlignmentWorkflow
import de.dkfz.tbi.otp.workflow.alignment.roddy.wgbs.WgbsWorkflow
import de.dkfz.tbi.otp.workflow.analysis.aceseq.AceseqWorkflow
import de.dkfz.tbi.otp.workflow.analysis.indel.IndelWorkflow
import de.dkfz.tbi.otp.workflow.analysis.snv.SnvWorkflow
import de.dkfz.tbi.otp.workflow.analysis.sophia.SophiaWorkflow
import de.dkfz.tbi.otp.workflowExecution.*
import de.dkfz.tbi.otp.workflowExecution.commands.CreateCommand
import de.dkfz.tbi.otp.workflowTest.WorkflowTestProperty

import static de.dkfz.tbi.otp.dataprocessing.ProcessingOption.OptionName.*

/**
 * This script configures workflow test properties that were previously configured
 * in .otp.properties files.
 *
 * This script is automatically loaded by AbstractWorkflowSpec
 * during test setup if configured via otp.testing.workflows.init.script property
 * in .otp.properties file.
 *
 * Note: Adapt this file to fit your local workflow test environment. Values in '<...>' are placeholder for your environment settings.
 */

@Field
TestConfigService configService = ctx.configService

@Field
ConfigSelectorService configSelectorService = ctx.configSelectorService

@Field
ProcessingOptionService processingOptionService = ctx.processingOptionService

/**
 * Map of workflow test properties.
 * Please adapt this map to fit your local workflow test environment.
 * @see WorkflowTestProperty
 */
Map<WorkflowTestProperty, String> workflowTestProperties = [
        // Required properties for workflow tests
        (WorkflowTestProperty.TEST_WORKFLOW_INPUT_DIR)                        : "</path/to/your-reference-data>",
        (WorkflowTestProperty.TEST_WORKFLOW_RESULT_DIR)                       : "</path/to/your-test-result>",
        (WorkflowTestProperty.TEST_WORKFLOW_RODDY_SHARED_FILES_BASE_DIRECTORY): '</path/to/your-legacy-share>',
        (WorkflowTestProperty.TEST_WORKFLOW_RODDY_VIRTUAL_ENVS_DIRECTORY)     : '</path/to/your-virtualenvs>',
        (WorkflowTestProperty.TEST_WORKFLOW_QUEUE)                            : '<your-queue>',
        (WorkflowTestProperty.TEST_WORKFLOW_CONFIG_SUFFIX)                    : '<your-config-suffix>',
]

/**
 * setting module configurations
 */
void settingModuleSystem() {
    println "init module system"

    processingOptionService.createOrUpdate(COMMAND_LOAD_MODULE_LOADER, "")

    processingOptionService.createOrUpdate(COMMAND_ENABLE_MODULE, "module load")

    // fastqc
    processingOptionService.createOrUpdate(COMMAND_FASTQC, "fastqc")

    // roddy / bam import
    processingOptionService.createOrUpdate(COMMAND_GROOVY, 'groovy')
    processingOptionService.createOrUpdate(COMMAND_ACTIVATION_GROOVY, 'module load <YOUR_GROOVY_VERSION>')

    // roddy
    processingOptionService.createOrUpdate(COMMAND_ACTIVATION_JAVA, 'module load <YOUR_JAVA_VERSION>')

    // bam import
    processingOptionService.createOrUpdate(COMMAND_SAMTOOLS, 'samtools')
    processingOptionService.createOrUpdate(COMMAND_ACTIVATION_SAMTOOLS, 'module load <YOUR_SAMTOOLS_VERSION>')
}

/**
 * setting roddy configurations
 */
void settingRoddy() {
    String roddyBasePath = "<BASE_RODDY_PATH>"
    String roddyVersion = "<RODDY_VERSION>"
    processingOptionService.createOrUpdate(RODDY_PATH, "${roddyBasePath}/roddy/${roddyVersion}")
    processingOptionService.createOrUpdate(RODDY_BASE_CONFIGS_PATH, "${roddyBasePath}/configs")
    processingOptionService.createOrUpdate(RODDY_APPLICATION_INI, "${roddyBasePath}/applicationProperties-test.ini")
    processingOptionService.createOrUpdate(RODDY_FEATURE_TOGGLES_CONFIG_PATH, "${roddyBasePath}/configs/featureToggles.ini")
}

/**
 * configure apptainer for roddy
 */
void configureApptainer() {
    println "configure Apptainer"
    List<Workflow> roddyWorkflows = [
            // alignment
            PanCancerWorkflow.WORKFLOW,
            WgbsWorkflow.WORKFLOW,
            RnaAlignmentWorkflow.WORKFLOW,

            // analysis
            SnvWorkflow.WORKFLOW,
            IndelWorkflow.WORKFLOW,
            SophiaWorkflow.WORKFLOW,
            AceseqWorkflow.WORKFLOW,
    ].collect {
        println "- ${it}"
        CollectionUtils.exactlyOneElement(Workflow.findAllByName(it), "Could not find '${it}'")
    }

    println configSelectorService.create(new CreateCommand([
            selectorName: 'Roddy apptainer',
            type        : SelectorType.GENERIC,
            workflows   : roddyWorkflows,
            value       : """
                            {
                                "RODDY": {
                                    "cvalues": {
                                        "jobExecutionEnvironment": {
                                            "type": "string",
                                            "value": "apptainer"
                                        },
                                        "apptainerArguments": {
                                            "type": "string",
                                            "value": "--contain"
                                        },
                                        "containerEnginePath": {
                                            "type": "path",
                                            "value": "/usr/bin/apptainer"
                                        },
                                        "containerImage": {
                                            "type": "path",
                                            "value": "<YOUR_APPTAINER_IMAGE>"
                                        },
                                        "containerMounts": {
                                            "type": "bashArray",
                                            "value": "( <YOUR_MOUNT_LIST> )"
                                        }
                                    }
                                }
                            }
                            """
    ]))
}

/**
 * configure Vep for snv and indel for roddy
 */
void configureVepForSnvAndIndelLocationSpecific() {
    println "configure vep for SNV and Indel"
    List<Workflow> roddyWorkflows = [
            // analysis
            SnvWorkflow.WORKFLOW,
            IndelWorkflow.WORKFLOW,
    ].collect {
        println "- ${it}"
        CollectionUtils.exactlyOneElement(Workflow.findAllByName(it), "Could not find '${it}'")
    }

    /**
     * Also the fragment is reference genome specific, in the workflow tests there is only one reference genome used,
     * which is also loaded later and therefore not available when this script is loaded
     */
    println configSelectorService.create(new CreateCommand([
            selectorName: 'VEP configuration',
            type        : SelectorType.GENERIC,
            workflows   : roddyWorkflows,
            value       : """
                            {
                                "RODDY": {
                                    "cvalues": {
                                        "VEP_CACHE_BASE": {
                                            "type": "path",
                                            "value": "<PATH_TO_VEP>"
                                        }
                                    }
                                }
                            }
                            """
    ]))
}

/**
 * Configure workflow-specific settings with example configurations.
 * This method demonstrates how to configure various workflows
 * using the ConfigSelectorService
 * @see ConfigSelectorService#create().
 */
void configureWorkflowSpecificSettings() {
    String workflowName = "nf-seq-qc"
    List<Workflow> workflowsByName = [CollectionUtils.exactlyOneElement(Workflow.findAllByName(workflowName), "Could not find '${workflowName}'")]
    String copyCheckName = "nf-copy-check"
    List<Workflow> copyCheckWorkflows = [CollectionUtils.exactlyOneElement(Workflow.findAllByName(copyCheckName), "Could not find '${copyCheckName}'")]

    // the global WESKIT values of the site, for all WES workflows
    println configSelectorService.create(new CreateCommand([
            selectorName: 'weskit selector',
            type        : SelectorType.GENERIC,
            workflows   : workflowsByName + copyCheckWorkflows,
            value       : """
                            {
                                "WESKIT": {
                                    "MAX_MEMORY": "512M",
                                    "MAX_RUNTIME": "24:00",
                                }
                            }
                          """
    ]))

    println configSelectorService.create(new CreateCommand([
            selectorName: 'Nextflow selector',
            type        : SelectorType.GENERIC,
            workflows   : workflowsByName,
            value       : """
                            {
                                "WESKIT": {
                                    "WORKFLOW_TYPE_VERSION": "<WORKFLOW_TYPE_VERSION>",
                                    "PROFILE": "<PROFILE>",
                                }
                            }
                          """
    ]))

    println configSelectorService.create(new CreateCommand([
            selectorName: 'nf-seq-qc selector',
            type        : SelectorType.GENERIC,
            workflows   : workflowsByName,
            value       : """
                            {
                                "WESKIT": {
                                    "WORKFLOW_CONFIG_URL": "<WORKFLOW_CONFIG_URL>",
                                }
                            }
                          """
    ]))

    println configSelectorService.create(new CreateCommand([
            selectorName: 'nf-copy-check Nextflow selector',
            type        : SelectorType.GENERIC,
            workflows   : copyCheckWorkflows,
            value       : """
                            {
                                "WESKIT": {
                                    "WORKFLOW_TYPE_VERSION": "<NF_COPY_CHECK_WORKFLOW_TYPE_VERSION>",
                                    "PROFILE": "<NF_COPY_CHECK_PROFILE>",
                                }
                            }
                          """
    ]))

    println configSelectorService.create(new CreateCommand([
            selectorName: 'nf-copy-check selector',
            type        : SelectorType.GENERIC,
            workflows   : copyCheckWorkflows,
            value       : """
                            {
                                "WESKIT": {
                                    "WORKFLOW_CONFIG_URL": "<NF_COPY_CHECK_WORKFLOW_CONFIG_URL>",
                                }
                            }
                          """
    ]))
}

// Execute the configuration
try {
    println("=== Starting workflow test initialization ===")

    configService.storeWorkflowTestProperties(workflowTestProperties)
    settingModuleSystem()
    settingRoddy()

    if (Workflow.count == 0) {
        println "Skip fragment configuration, since no workflows in new system initialized"
    } else {
        configureApptainer()
        configureVepForSnvAndIndelLocationSpecific()
        configureWorkflowSpecificSettings()
    }

    println("=== Workflow test initialization completed successfully ===")
} catch (Exception e) {
    println("ERROR: Workflow test initialization failed: ${e.message}")
    e.printStackTrace()
    throw e
}
