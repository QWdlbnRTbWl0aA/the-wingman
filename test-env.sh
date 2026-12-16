#!/usr/bin/env bash
# Source this file in Bash to use an in-memory H2 database for tests.
if [[ ${BASH_SOURCE[0]} == "$0" ]]; then
    echo 'Run source ./test-env.sh to set variables in your current shell.' >&2
    exit 1
fi

export SAMMY_DB_USER=sa
export SAMMY_DB_PASSWORD=test
export SPRING_DATASOURCE_URL='jdbc:h2:mem:sammy;DB_CLOSE_DELAY=-1'
