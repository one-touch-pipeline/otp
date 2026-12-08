#!/bin/bash
#
# Copyright 2011-2026 The OTP authors
#
# Permission is hereby granted, free of charge, to any person obtaining a copy
# of this software and associated documentation files (the "Software"), to deal
# in the Software without restriction, including without limitation the rights
# to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
# copies of the Software, and to permit persons to whom the Software is
# furnished to do so, subject to the following conditions:
#
# The above copyright notice and this permission notice shall be included in all
# copies or substantial portions of the Software.
#
# THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
# IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
# FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
# AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
# LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
# OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
# SOFTWARE.


# Checks, that an image built by a job of .gitlab-ci-create-image.yml was rebuilt and all its references were updated,
# if its build context changed on this branch. This catches e.g. a Dependabot MR, that only changes a FROM line.
#
# For every job with IMAGE_NAME and PATH_CHECK_CHANGES: if files below PATH_CHECK_CHANGES differ from the base, no
# reference '<IMAGE_NAME>:<tag>' in the repository may still use a tag, that is referenced on the base.
#
# usage: check-image-tags-updated.sh [<base>]    base defaults to origin/master

set -euo pipefail

CI_FILE=.gitlab-ci-create-image.yml
BASE=$(git merge-base HEAD "${1:-origin/master}")

# prints the tags used in references to the image $1 in revision $2
tags() {
  git grep -hoE "/$1:[A-Za-z0-9._-]+" "$2" -- . | sed -e 's/.*://' | sort -u || true
}

# prints "<job> <image name> <path>" for each job building an image, separated by the ASCII unit separator \037:
# job names may contain spaces, and unlike a tab it is no IFS whitespace, so 'read' keeps an empty image name
FS_SEP=$'\037'
JOBS=$(awk -v OFS="${FS_SEP}" '
  /^[A-Za-z][^:]*:/ { job = $0; sub(/:.*/, "", job); image = "" }
  /^ +IMAGE_NAME:/ { image = $2 }
  /^ +PATH_CHECK_CHANGES:/ { print job, image, $2 }
' "${CI_FILE}")

if [ -z "${JOBS}" ]; then
  echo "No jobs with IMAGE_NAME and PATH_CHECK_CHANGES found in '${CI_FILE}'"
  exit 1
fi

problems=0
while IFS="${FS_SEP}" read -r job image path; do
  if [ -z "${image}" ]; then
    echo "Job '${job}' in '${CI_FILE}' has PATH_CHECK_CHANGES, but no IMAGE_NAME before it"
    problems=1
    continue
  fi
  # 'docker/database/**/*' -> 'docker/database', since a git pathspec '**/*' doesn't match files directly in the dir
  dir="${path%/\*\*/\*}"

  if git diff --quiet "${BASE}" HEAD -- "${dir}"; then
    echo "${image}: '${dir}' unchanged"
    continue
  fi

  newTags=$(tags "${image}" HEAD)
  if [ -z "${newTags}" ]; then
    echo "${image}: '${dir}' changed, the image is not referenced anywhere"
    continue
  fi

  staleTags=$(comm -12 <(echo "${newTags}") <(tags "${image}" "${BASE}"))
  if [ -n "${staleTags}" ]; then
    echo "${image}: '${dir}' changed, but these references still use the tag from the base:"
    for tag in ${staleTags}; do
      git grep -nF "/${image}:${tag}" HEAD -- . | sed -e 's/^HEAD:/  /'
    done
    echo "  -> run the manual job '${job}' on this branch and use the new date tag in all references"
    problems=1
  else
    echo "${image}: '${dir}' changed, references use the new tag(s): ${newTags//$'\n'/, }"
  fi
done <<< "${JOBS}"

exit "${problems}"
