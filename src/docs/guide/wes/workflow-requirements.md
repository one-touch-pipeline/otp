WES workflow requirements
=========================

This document is the contract between a workflow developer who hands a new workflow over to OTP and the OTP
developer who integrates it. OTP runs these workflows through WESna (formerly WESkit), a GA4GH Workflow Execution
Service (WES).

Scope
-----

- Nextflow workflows only. WESna also runs Snakemake workflows, and OTP's WES code knows the type
  (`WesWorkflowType.SNAKE_MAKE`), but OTP is not ready for them yet:
  - The WES run pages only show Nextflow's log and HTML report, not Snakemake's log.
  - OTP sends a fixed set of six engine parameters, so Snakemake-only WESna options such as `job-limit` can't be set
    from OTP.
  - OTP has no Snakemake workflow yet to check the requirements against.
- The general rules for running any workflow under WESna are not repeated here. They are in WESna's
  [Workflow Requirements](https://odcf-gitlab.dkfz.de/ODCF/wesna/api/-/blob/main/docs/operators/workflows/Requirements.adoc)
  document, and this document refers to them by ID, for example WRQ-NFL-3. A workflow must meet those rules and
  the OTP-specific items below.
- The WESna link points to the DKFZ-internal GitLab. If you can't open it, ask the OTP team for a copy.

How OTP runs a workflow
-----------------------

1. A workflow developer writes a Nextflow workflow. For example, nf-seq-qc runs FastQC on sequence files.
2. The workflow is installed on the WESna server, in its own folder, for example `nf-seq-qc_1.2.2/`.
3. To run it, OTP sends WESna a request: which workflow, which settings (parameters), and which folder to work in.
4. WESna starts Nextflow on the cluster, and Nextflow runs the workflow in that folder.
5. When the run ends, OTP checks that it succeeded and that every expected result file exists, can be read and isn't
   empty. Then OTP uses the results, for example by showing them to users.

OTP's settings for a workflow are kept in its workflow configuration. The part under the key `WESKIT` holds the
settings for WESna itself, such as where the workflow is installed. Everything else in the configuration is sent
to the workflow as a parameter.

Who provides what:

| Who                | What they provide                                                                                            |
|--------------------|--------------------------------------------------------------------------------------------------------------|
| Workflow developer | The workflow, and a description of it: the checklist in Part 1                                               |
| OTP developer      | The OTP code for the workflow, which also fills in the values that change with every run (Part 3)           |
| Operator           | The installation on the WESna server, and OTP's workflow configuration (the `WESKIT` settings, fixed values) |
| WESna              | Nothing of its own: it passes OTP's parameters to Nextflow and starts the run on the cluster                 |

The workflow developer describes the parameters but doesn't provide their values. The values come from OTP's code
and from the operator's configuration.

Part 1: Checklist for workflow developers
-----------------------------------------

Describe your workflow by answering every item. Items marked "optional" may be left out. Part 2 shows the answers
for nf-seq-qc.

### Workflow

- [ ] Name, version (`manifest.version`) and entry script (usually `main.nf`).
- [ ] Minimum Nextflow version (`manifest.nextflowVersion`), meeting WESna's minimum (WRQ-NFL-1).
- [ ] The workflow meets WESna's workflow requirements. In particular, say where the cluster job names required by
  WRQ-NFL-3 are set: in the workflow's `nextflow.config`, or in a configuration the WESna operator adds.

### Parameters

- [ ] Every parameter, with its name, meaning, format and default value.
- [ ] Which parameter takes the input files, and in what form (for example a comma-separated list of paths).
- [ ] Which parameter takes the folder for the results.
- [ ] Whether the workflow stops when it gets a parameter it doesn't know.

### Results

- [ ] Every result file, with its path inside the results folder.
- [ ] Which result files are meant for users.

### Success and failure

- [ ] The workflow exits with code 0 only when all results were written (WRQ-COM-6).
- [ ] The meaning of every other exit code the workflow uses.

### Installation

- [ ] Build steps needed before installation (WRQ-NFL-8).
- [ ] The containers the workflow needs.
- [ ] The Nextflow profiles to use: one for the cluster and one for the software environment.
- [ ] Memory and runtime that Nextflow itself needs (WRQ-NFL-10).

### Examples (optional)

- [ ] Optional: example `nextflow run` calls with human data and with mouse data, including all parameter values.

### What OTP expects from every workflow

These aren't questions to answer, but rules the workflow has to follow so that OTP can use it:

- **Result names are predictable.** OTP works out the result file names before the run, from the input file names
  alone, and checks after the run that they all exist, can be read and aren't empty.
- **Every run starts in an empty folder.** OTP creates a fresh folder for each run. The workflow must not rely on
  files from an earlier run.
- **Exit code 0 means success.** OTP accepts a run only if WESna reports it as finished (`COMPLETE`) with exit
  code 0 or no exit code. Only then does it check the result files.
- **Error messages go into the logs.** Only operators see WESna runs and their logs in OTP: the run state, the run
  request OTP sent, the stdout and stderr of Nextflow, the task logs, the WESna log, `.nextflow.log` from the run
  folder, and an HTML report if the run folder contains a file whose name starts with `report` and ends with
  `.html`. Users only see the results OTP shows them.
- **Parameters aren't secret.** Parameter values show up on these pages and in OTP's logs, so they must not
  contain passwords or other secrets.
- **Unknown parameters.** If the workflow stops on parameters it doesn't know, OTP's configuration may contain
  only parameters the workflow accepts, because OTP sends all of them (see "How OTP runs a workflow").

Part 2: Example: nf-seq-qc 1.2.2
--------------------------------

The Part 1 checklist answered for nf-seq-qc, the first workflow OTP runs through WESna.

### Workflow

- Name `nf-seq-qc`, version 1.2.2, entry script `main.nf`.
- Nextflow 23.10.1 or newer.
- Job names (WRQ-NFL-3): nf-seq-qc's `nextflow.config` doesn't set them. Whether the WESna installation adds the
  setting is unconfirmed and still has to be clarified with the workflow developer.

### Parameters

- `input`: the files to check, as a comma-separated list of paths. Accepted are FASTQ or SAM files, plain, compressed
  (`.gz`, `.bz2`) or in an archive (such as `.tar.gz`, `.zip`), and BAM or CRAM files. OTP fills it in for every
  run with the run's sequence files.
- `outputDir`: the folder for the results. Default `./`. OTP fills it in for every run with the run's folder.
- `maxCpus`: the maximum number of CPUs for one task. Default 1. OTP's code doesn't set it, so the default is used
  unless an operator adds it to the configuration.
- Unknown parameters: nf-seq-qc accepts only these three. Any other parameter stops the run with exit code 1.

### Results

- For every input file, a folder `<input file name>_reports/` with `<name>_fastqc.zip` and `<name>_fastqc.html`.
  `<name>` is the input file name without its file-type endings, so `sample1.fastq.gz` gives
  `sample1.fastq.gz_reports/sample1_fastqc.zip`.
- OTP requires only the `_fastqc.zip`: it checks the file after the run and loads its contents into its database.
  It links the `_fastqc.html` report for users if the file is there.
- OTP works out these names itself and removes fewer file-type endings than nf-seq-qc: only `.tar.gz`, `.tar.bz2`,
  `.gz`, `.bz2`, `.txt`, `.fastq`, `.fq`, `.csfastq`, `.sam` and `.bam`. For inputs such as `.cram` or `.tgz`, OTP
  would expect other names than nf-seq-qc writes, so OTP can only use it for the file types these endings cover.

### Success and failure

- 0: all reports were written.
- 1: unknown parameter.
- 2: no input files.
- 3: two input files with the same file name.
- 4: the results folder can't be written to.

### Installation

- Folder and entry script: `nf-seq-qc_1.2.2/main.nf`. OTP stores this path in the configuration key
  `WESKIT.WORKFLOW_CONFIG_URL`.
- Build step: `./gradlew jar` compiles its helper code.
- Container: `registry.gitlab.com/one-touch-pipeline/workflows/nf-seq-qc:1.2.2`.
- Profiles: `lsf` or `slurm` for the cluster; `apptainer`, `singularity`, `docker` or `mamba` for the software.
- Profile choice, memory and runtime: set by the operators in OTP's configuration; OTP's code doesn't contain them.

### Examples (optional)

- No human or mouse examples. Its integration tests run
  `nextflow run main.nf -profile test,<profile> --input=<file1>,<file2> --outputDir=<folder>`.

Part 3: Steps for OTP developers
--------------------------------

With the answers from Part 1, an OTP developer adds the workflow to OTP. Each step names the nf-seq-qc file to use
as a model.

1. **Register the workflow.** Add the workflow, its API version and its version to the default values, so they
   exist in every OTP database. The workflow's bean name must match the workflow class from step 2.
   - `migrations/changelogs/defaultValues/workflows.sql` (name `nf-seq-qc`, bean `wesFastQcWorkflow`)
   - `migrations/changelogs/defaultValues/workflow-api-versions.sql`
   - `migrations/changelogs/defaultValues/workflow-versions.sql` (version `1.2.2`)
2. **Write the workflow class.** It names the workflow and lists its jobs in order. Include
   `WeskitCheckFragmentKeysJob`, so that a run stops early if one of the `WESKIT` keys from step 8 is missing.
   - `src/main/groovy/de/dkfz/tbi/otp/workflow/fastqc/WesFastQcWorkflow.groovy`
3. **Write the prepare job.** It sets up the run folder and records, before the run, where each result file will
   be. Uses Part 1 "Results".
   - `src/main/groovy/de/dkfz/tbi/otp/workflow/fastqc/FastqcWesPrepareJob.groovy`
   - `grails-app/services/de/dkfz/tbi/otp/infrastructure/fastqc/FastqcWorkFileService.groovy`
4. **Write the execute job.** It extends `AbstractExecuteWesPipelineJob` and implements three methods. Uses Part 1
   "Parameters".
   - `getWorkflowType`: returns `WesWorkflowType.NEXTFLOW`.
   - `getRunSpecificParameters`: returns the values that change with every run, under the workflow's own
     parameter names. Each entry of the returned map becomes one WESna run in its own folder.
   - `shouldWeskitJobSend`: returns `false` if no run is needed. nf-seq-qc skips the run when FastQC reports from
     the sequencing center can be copied instead.
   - `src/main/groovy/de/dkfz/tbi/otp/workflow/fastqc/FastqcExecuteWesPipelineJob.groovy`
5. **Write the validation job.** It extends `AbstractWesValidationJob` and lists the result files that must exist
   after the run, be readable and not be empty. Uses Part 1 "Results" and "Success and failure".
   - `src/main/groovy/de/dkfz/tbi/otp/workflow/fastqc/FastqcWesValidationJob.groovy`
6. **Write the jobs that use the results.** These depend on the workflow. For nf-seq-qc, OTP loads each
   `_fastqc.zip` into the database and links each `_fastqc.html` report that exists. Uses Part 1 "Results".
   - `src/main/groovy/de/dkfz/tbi/otp/workflow/fastqc/FastqcParseJob.groovy`
   - `src/main/groovy/de/dkfz/tbi/otp/workflow/fastqc/FastqcLinkJob.groovy`
7. **Connect a decider.** A decider in OTP's decider chain creates the runs for new data. nf-seq-qc shares its
   decider with the older Bash FastQC workflow; each project chooses one of the two in its workflow selection.
   - `grails-app/services/de/dkfz/tbi/otp/workflowExecution/decider/FastqcDecider.groovy`
8. **Have the operators set up the configuration.** For the projects that use the workflow, they create a
   configuration with any fixed parameters and these five `WESKIT` keys: `WORKFLOW_CONFIG_URL`,
   `WORKFLOW_TYPE_VERSION`, `PROFILE`, `MAX_MEMORY` and `MAX_RUNTIME`. Uses Part 1 "Installation". The workflow
   test setup shows a minimal example with `WORKFLOW_CONFIG_URL`.
   - `src/workflow-test/resources/mockedWorkflowTestInit.groovy`
9. **Add a workflow test.** It runs the workflow end to end.
   - `src/workflow-test/groovy/de/dkfz/tbi/otp/workflowTest/fastqc/WesFastqcWorkflowSpec.groovy`

Running the workflow via WESna
------------------------------

OTP's execute job decides how many WESna runs a workflow step needs: one for each entry of the map that its
`getRunSpecificParameters` method returns. Each entry maps a run folder to the run-specific parameters for that
run. Before it sends anything, OTP empties the step's work folder and creates each run folder. For nf-seq-qc, the
run folder is the step's work folder.

For each run, `WeskitAccessService.runWorkflow` sends one WES run request with these fields:

| Request field                | Value                                                                                                                                                                    | Set in OTP by                                                   |
|------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------|
| `workflow_params`            | Every top-level key of the run's combined configuration except `WESKIT`, merged with the run-specific parameters. If both define a key, the configuration value is used. `WESKIT` is reserved: OTP removes it before sending, so it can't be a workflow parameter, not even as a run-specific parameter. | `AbstractExecuteWesPipelineJob`, `MapUtilService`               |
| `workflow_type`              | `NFL` for Nextflow                                                                                                                                                       | `WesWorkflowType`, via the execute job's `getWorkflowType`      |
| `workflow_type_version`      | Configuration key `WESKIT.WORKFLOW_TYPE_VERSION`                                                                                                                         | `AbstractExecuteWesPipelineJob`, `WeskitCheckFragmentKeysJob`   |
| `workflow_url`               | Configuration key `WESKIT.WORKFLOW_CONFIG_URL`                                                                                                                           | `AbstractExecuteWesPipelineJob`, `WeskitCheckFragmentKeysJob`   |
| `workflow_engine_parameters` | The six engine parameters below                                                                                                                                          | `WesWorkflowEngineParameter`, `AbstractExecuteWesPipelineJob`   |
| `tags`                       | `run_dir`: the run folder, relative to OTP's WES data directory                                                                                                          | `WeskitAccessService`                                           |

The engine parameters:

| Engine parameter  | Value                                                                                                         |
|-------------------|---------------------------------------------------------------------------------------------------------------|
| `accounting-name` | The project name if the processing option `ENABLE_ACCOUNTING_FOR_WESKIT` is on, otherwise empty (null). OTP first replaces every character other than letters, digits and `-` with `-`, so the cluster account must use that form of the name (for example, `my project_1` becomes `my-project-1`). |
| `job-name`        | `otp_<workflow>_<job>_<workflow run>_<step id>`                                                               |
| `queue`           | The queue of the project's processing priority                                                                |
| `max-memory`      | Configuration key `WESKIT.MAX_MEMORY`                                                                         |
| `max-runtime`     | Configuration key `WESKIT.MAX_RUNTIME`                                                                        |
| `profile`         | Configuration key `WESKIT.PROFILE`                                                                            |

WESna writes `workflow_params` to a parameter file that it passes to Nextflow (WRQ-COM-2).
