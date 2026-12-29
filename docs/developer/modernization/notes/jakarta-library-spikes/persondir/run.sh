#!/bin/bash
# usage: run.sh <label> <gradle -P args...>; saves the JUnit XML and log under logs/<label>; UPORTAL is the uPortal checkout
l=$1; shift; mkdir -p logs/$l
timeout 900 "$UPORTAL"/gradlew --no-daemon -q -p . test --rerun "$@" > logs/$l/gradle.log 2>&1; rc=$?
cp build/test-results/test/*.xml logs/$l/ 2>/dev/null
echo "$l exit=$rc $(grep -h -oE 'tests="[0-9]+" skipped="[0-9]+" failures="[0-9]+" errors="[0-9]+"' logs/$l/*.xml | tr '\n' ' ') $(grep -h -oE 'spring=[^<]*' logs/$l/*.xml | head -1)"
